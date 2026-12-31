import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const BUCKET = "subscription-receipts";
const MAX_BYTES = 262_144; // 256 KB hard cap (client targets 10-20 KB JPEG)
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const PATH_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/receipt\.(jpg|png|webp)$/;

type CanonicalReceiptRequest = {
  id: string;
  account_id: string;
  receipt_path: string | null;
  state: string;
  receipt_purged_at: string | null;
  receipt_sha256: string | null;
  decided_at: string | null;
};

function json(body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

function detectImageMime(bytes: Uint8Array): string | null {
  if (bytes.length < 12) return null;
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return "image/jpeg";
  if (
    bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47 &&
    bytes[4] === 0x0d && bytes[5] === 0x0a && bytes[6] === 0x1a && bytes[7] === 0x0a
  ) return "image/png";
  if (
    bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46 &&
    bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50
  ) return "image/webp";
  return null;
}

async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

function isStorageMissingError(error: unknown): boolean {
  const msg = String((error as { message?: string } | null)?.message ?? error ?? "").toLowerCase();
  return msg.includes("not found") || msg.includes("no such") || msg.includes("404");
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return json({ error: "METHOD_NOT_ALLOWED" }, 405);

  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) return json({ error: "AUTH_REQUIRED" }, 401);

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  if (!supabaseUrl || !anonKey || !serviceKey) return json({ error: "SERVER_CONFIG" }, 500);

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
  });
  const { data: userData, error: userErr } = await userClient.auth.getUser();
  if (userErr || !userData?.user) return json({ error: "AUTH_REQUIRED" }, 401);
  const uid = userData.user.id;

  let payload: Record<string, unknown>;
  try {
    payload = await req.json();
  } catch {
    return json({ error: "INVALID_JSON" }, 400);
  }

  const action = String(payload.action ?? "signed_url").trim();
  const { data: isOwnerRes } = await userClient.rpc("sub_v2_is_owner");
  const isOwner = isOwnerRes === true;
  const adminClient = createClient(supabaseUrl, serviceKey);

  // Batch cleanup of expired decided receipt images (owner-only; never touches PENDING).
  if (action === "purge_expired_receipts") {
    if (!isOwner) return json({ error: "OWNER_REQUIRED" }, 403);
    const rawDays = Number(payload.older_than_days ?? 30);
    const olderThanDays = Number.isFinite(rawDays)
      ? Math.max(1, Math.min(Math.trunc(rawDays), 3650))
      : 30;
    const rawLimit = Number(payload.limit ?? 50);
    const limit = Number.isFinite(rawLimit)
      ? Math.max(1, Math.min(Math.trunc(rawLimit), 200))
      : 50;

    const { data: rowsRes, error: listErr } = await adminClient.rpc("sub_v2_list_purgeable_receipts", {
      p_older_than_days: olderThanDays,
      p_limit: limit,
    });
    if (listErr) return json({ error: listErr.message ?? "PURGE_LIST_FAILED" }, 400);

    const rows = Array.isArray(rowsRes) ? rowsRes as Array<{ id: string; receipt_path: string }> : [];
    let purgedCount = 0;
    let failedCount = 0;

    for (const item of rows) {
      if (!item?.id || !item?.receipt_path || !PATH_RE.test(item.receipt_path)) {
        failedCount += 1;
        continue;
      }
      const { error: rmErr } = await adminClient.storage.from(BUCKET).remove([item.receipt_path]);
      if (rmErr && !isStorageMissingError(rmErr)) {
        failedCount += 1;
        continue;
      }
      const { error: markErr } = await adminClient.rpc("sub_v2_mark_receipt_purged", {
        p_request_id: item.id,
        p_purged_by: uid,
      });
      if (markErr) {
        failedCount += 1;
      } else {
        purgedCount += 1;
      }
    }

    return json({
      older_than_days: olderThanDays,
      scanned_count: rows.length,
      purged_count: purgedCount,
      failed_count: failedCount,
    });
  }

  // F-01: All single-request actions resolve canonical receipt_path strictly from DB by request_id.
  const requestId = payload.request_id ? String(payload.request_id).trim() : "";
  if (!UUID_RE.test(requestId)) return json({ error: "INVALID_REQUEST_ID" }, 400);

  const { data: canonicalData, error: canonicalErr } = await adminClient.rpc(
    "sub_v2_get_request_for_receipt",
    { p_request_id: requestId },
  );
  if (canonicalErr) return json({ error: canonicalErr.message ?? "REQUEST_LOOKUP_FAILED" }, 400);
  const row = canonicalData as CanonicalReceiptRequest | null;
  if (!row || !row.id) return json({ error: "REQUEST_NOT_FOUND" }, 404);

  const isRequester = row.account_id.toLowerCase() === uid.toLowerCase();
  if (action === "purge_receipt") {
    if (!isOwner) return json({ error: "OWNER_REQUIRED" }, 403);
    if (row.state !== "APPROVED" && row.state !== "REJECTED") {
      return json({ error: "CANNOT_PURGE_PENDING" }, 409);
    }
    if (row.receipt_purged_at) {
      return json({ request_id: row.id, already_purged: true, purged_at: row.receipt_purged_at });
    }
    if (!row.receipt_path) {
      return json({ error: "RECEIPT_NOT_FOUND" }, 404);
    }
    if (!PATH_RE.test(row.receipt_path)) {
      return json({ error: "INVALID_RECEIPT_PATH" }, 400);
    }
    const { error: rmErr } = await adminClient.storage.from(BUCKET).remove([row.receipt_path]);
    if (rmErr && !isStorageMissingError(rmErr)) {
      return json({ error: "RECEIPT_DELETE_FAILED" }, 500);
    }
    const { data: markData, error: markErr } = await adminClient.rpc("sub_v2_mark_receipt_purged", {
      p_request_id: row.id,
      p_purged_by: uid,
    });
    if (markErr) return json({ error: markErr.message ?? "PURGE_MARK_FAILED" }, 400);
    return json({
      request_id: row.id,
      already_purged: markData?.already_purged ?? false,
      purged_at: markData?.purged_at ?? null,
    });
  }

  if (!isOwner && !isRequester) return json({ error: "FORBIDDEN" }, 403);
  if (row.receipt_purged_at) return json({ error: "RECEIPT_PURGED" }, 410);
  if (!row.receipt_path || !PATH_RE.test(row.receipt_path)) {
    return json({ error: "RECEIPT_NOT_FOUND" }, 404);
  }
  const receiptPath = row.receipt_path;

  if (action === "signed_url") {
    const { data, error } = await adminClient.storage.from(BUCKET).createSignedUrl(receiptPath, 300);
    if (error || !data?.signedUrl) return json({ error: "RECEIPT_NOT_FOUND" }, 404);
    return json({ signed_url: data.signedUrl, expires_in: 300 });
  }

  if (action === "verify") {
    if (row.state !== "PENDING") return json({ error: "REQUEST_NOT_PENDING" }, 409);

    const { data: blob, error: dlErr } = await adminClient.storage.from(BUCKET).download(receiptPath);
    if (dlErr || !blob) return json({ error: "RECEIPT_NOT_FOUND" }, 404);
    const bytes = new Uint8Array(await blob.arrayBuffer());
    if (bytes.length === 0 || bytes.length > MAX_BYTES) return json({ error: "INVALID_SIZE" }, 400);
    const detectedMime = detectImageMime(bytes);
    if (!detectedMime) return json({ error: "INVALID_IMAGE_CONTENT" }, 400);
    const digest = await sha256Hex(bytes);

    const { data: recRes, error: recErr } = await adminClient.rpc("sub_v2_record_receipt_verification", {
      p_request_id: row.id,
      p_receipt_path: receiptPath,
      p_sha256: digest,
      p_mime: detectedMime,
      p_size_bytes: bytes.length,
    });
    if (recErr) return json({ error: recErr.message ?? "VERIFY_RECORD_FAILED" }, 400);
    return json({
      valid: true,
      request_id: row.id,
      sha256: digest,
      mime: detectedMime,
      size_bytes: bytes.length,
      duplicate_count: recRes?.duplicate_count ?? 0,
    });
  }

  return json({ error: "INVALID_ACTION" }, 400);
});
