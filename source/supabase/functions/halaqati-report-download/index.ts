import {createDownloadHandler} from "./worker.mjs";
import {createSupabasePort} from "./supabase-port.mjs";
const base=Deno.env.get("SUPABASE_URL"),anon=Deno.env.get("SUPABASE_ANON_KEY"),service=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
if(!base||!anon||!service)throw Error("Missing server configuration");
Deno.serve(createDownloadHandler(createSupabasePort({base,anon,service})));
