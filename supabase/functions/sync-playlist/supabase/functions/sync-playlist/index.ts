import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

async function hashKey(key: string) {
  const bytes = new TextEncoder().encode(key);
  const hash = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(hash))
    .map(b => b.toString(16).padStart(2, "0"))
    .join("");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: cors });
  }

  const headers = { ...cors, "Content-Type": "application/json" };

  try {
    const { device_id, device_key } = await req.json();

    if (!device_id || !device_key) {
      return new Response(JSON.stringify({ error: "Faltan datos" }), {
        status: 400, headers
      });
    }

    const db = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );

    const { data: devices, error } = await db
      .from("devices")
      .select("id, device_key_hash, active")
      .eq("device_id", device_id)
      .limit(2);

    if (error || !devices || devices.length !== 1 || !devices[0].active) {
      return new Response(JSON.stringify({ error: "Dispositivo no válido" }), {
        status: 403, headers
      });
    }

    if (await hashKey(device_key) !== devices[0].device_key_hash) {
      return new Response(JSON.stringify({ error: "KEY incorrecta" }), {
        status: 403, headers
      });
    }

    const { data: playlist, error: playlistError } = await db
      .from("playlists")
      .select("playlist_name, playlist_url")
      .eq("device_id", devices[0].id)
      .eq("active", true)
      .limit(1)
      .maybeSingle();

    if (playlistError || !playlist) {
      return new Response(JSON.stringify({ error: "No hay lista asignada" }), {
        status: 404, headers
      });
    }

    return new Response(JSON.stringify({
      playlist_name: playlist.playlist_name,
      playlist_url: playlist.playlist_url
    }), { status: 200, headers });

  } catch {
    return new Response(JSON.stringify({ error: "Error interno" }), {
      status: 500, headers
    });
  }
});
