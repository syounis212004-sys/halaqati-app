import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const BUCKET = "subscription-receipts";
const MAX_BYTES = 5 * 1024 * 1024;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const PATH_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/receipt\.(jpg|png|webp)$/;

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
  const receiptPath = String(payload.receipt_path ?? "").trim();
  const requestId = payload.request_id ? String(payload.request_id).trim() : "";

  if (!PATH_RE.test(receiptPath)) return json({ error: "INVALID_RECEIPT_PATH" }, 400);
  const pathOwner = receiptPath.split("/")[0]?.toLowerCase() ?? "";

  const { data: isOwnerRes } = await userClient.rpc("sub_v2_is_owner");
  const isOwner = isOwnerRes === true;
  if (!isOwner && pathOwner !== uid.toLowerCase()) {
    return json({ error: "FORBIDDEN" }, 403);
  }

  const adminClient = createClient(supabaseUrl, serviceKey);

  if (action === "signed_url") {
    const { data, error } = await adminClient.storage.from(BUCKET).createSignedUrl(receiptPath, 300);
    if (error || !data?.signedUrl) return json({ error: "RECEIPT_NOT_FOUND" }, 404);
    return json({ signed_url: data.signedUrl, expires_in: 300 });
  }

  if (action === "verify") {
    if (!UUID_RE.test(requestId)) return json({ error: "INVALID_REQUEST_ID" }, 400);
    const { data: blob, error: dlErr } = await adminClient.storage.from(BUCKET).download(receiptPath);
    if (dlErr || !blob) return json({ error: "RECEIPT_NOT_FOUND" }, 404);
    const bytes = new Uint8Array(await blob.arrayBuffer());
    if (bytes.length === 0 || bytes.length > MAX_BYTES) return json({ error: "INVALID_SIZE" }, 400);
    const detectedMime = detectImageMime(bytes);
    if (!detectedMime) return json({ error: "INVALID_IMAGE_CONTENT" }, 400);
    const digest = await sha256Hex(bytes);
    const { data: recRes, error: recErr } = await adminClient.rpc("sub_v2_record_receipt_verification", {
      p_request_id: requestId,
      p_sha256: digest,
      p_mime: detectedMime,
      p_size_bytes: bytes.length,
    });
    if (recErr) return json({ error: recErr.message ?? "VERIFY_RECORD_FAILED" }, 400);
    return json({
      valid: true,
      sha256: digest,
      mime: detectedMime,
      size_bytes: bytes.length,
      duplicate_count: recRes?.duplicate_count ?? 0,
    });
  }

  return json({ error: "INVALID_ACTION" }, 400);
});
