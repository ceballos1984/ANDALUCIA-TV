import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";
const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
function response(data: object, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      ...corsHeaders,
      "Content-Type": "application/json",
    },
  });
}
async function sha256(value: string): Promise<string> {
  const bytes = new TextEncoder().encode(value);
  const hash = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}
Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return response({ error: "Método no permitido" }, 405);
  }
  try {
    const body = await req.json();
    const deviceId = body.device_id;
    const deviceKey = body.device_key;
    if (
      typeof deviceId !== "string" ||
      !/^\d{6}$/.test(deviceId) ||
      typeof deviceKey !== "string" ||
      !/^\d{6}$/.test(deviceKey)
    ) {
      return response({
        error: "Device ID y Device KEY deben tener exactamente 6 dígitos",
      }, 400);
    }
    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    );
    const { data: devices, error: deviceError } = await supabase
      .from("devices")
      .select("id, device_key_hash, active")
      .eq("device_id", deviceId)
      .limit(2);
    if (
      deviceError ||
      !devices ||
      devices.length !== 1 ||
      !devices[0].active
    ) {
      return response({
        error: "Dispositivo no válido o desactivado",
      }, 403);
    }
    const submittedHash = await sha256(deviceKey);
    if (submittedHash !== devices[0].device_key_hash) {
      return response({ error: "Device KEY incorrecta" }, 403);
    }
    const { data: playlist, error: playlistError } = await supabase
      .from("playlists")
      .select("playlist_name, playlist_url")
      .eq("device_id", devices[0].id)
      .eq("active", true)
      .limit(1)
      .maybeSingle();
    if (playlistError || !playlist) {
      return response({
        error: "No hay ninguna lista asignada a este dispositivo",
      }, 404);
    }
    return response({
      playlist_name: playlist.playlist_name,
      playlist_url: playlist.playlist_url,
    });
  } catch {
    return response({
      error: "Error interno del servidor",
    }, 500);
  }
});