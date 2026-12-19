import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";
const corsHeaders = {"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
function response(data: object, status=200) { return new Response(JSON.stringify(data), {status,headers:{...corsHeaders,"Content-Type":"application/json"}}); }
async function sha256(value:string):Promise<string>{const hash=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value));return Array.from(new Uint8Array(hash)).map(b=>b.toString(16).padStart(2,"0")).join("");}
async function recoveryKey(androidId:string, secret:string):Promise<string>{
 const key=await crypto.subtle.importKey("raw",new TextEncoder().encode(secret),{name:"HMAC",hash:"SHA-256"},false,["sign"]);
 const signature=new Uint8Array(await crypto.subtle.sign("HMAC",key,new TextEncoder().encode(androidId)));
 const value=((signature[0]<<24)|(signature[1]<<16)|(signature[2]<<8)|signature[3])>>>0;
 return String(100000+(value%900000));
}
Deno.serve(async(req:Request)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:corsHeaders});
 if(req.method!=="POST")return response({error:"Método no permitido"},405);
 try{
  const body=await req.json();
  const deviceId=typeof body.device_id==="string"?body.device_id:"";
  const deviceKey=typeof body.device_key==="string"?body.device_key:"";
  const androidId=typeof body.android_id==="string"?body.android_id:"";
  const pairingCode=typeof body.pairing_code==="string"?body.pairing_code:"";
  if(!/^[a-fA-F0-9]{16,64}$/.test(androidId))return response({error:"No se pudo identificar este dispositivo Android"},400);
  const serviceKey=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const supabase=createClient(Deno.env.get("SUPABASE_URL")!,serviceKey);
  const androidHash=await sha256(androidId.toLowerCase());
  const stableKey=await recoveryKey(androidHash,serviceKey);
  if(/^\d{6}$/.test(pairingCode)&&!(/^\d{4,6}$/.test(deviceId)&&/^\d{4,6}$/.test(deviceKey))){
   const {data:linked}=await supabase.from("devices").select("id").eq("android_id_hash",androidHash).maybeSingle();
   if(!linked){
    const {error:pairError}=await supabase.from("device_pairing_requests").upsert({android_id_hash:androidHash,pairing_code_hash:await sha256(pairingCode),expires_at:new Date(Date.now()+15*60*1000).toISOString()},{onConflict:"android_id_hash"});
    if(pairError){console.error("Error creando solicitud:",pairError);return response({error:"No se pudo crear el código de vinculación"},500);}
    return response({pairing_pending:true,pairing_code:pairingCode,message:"Introduce este código en el portal web para vincular el dispositivo."});
   }
  }
  let device:any=null;

  // La identidad Android vinculada tiene prioridad sobre los códigos antiguos
  // que puedan seguir guardados localmente después del emparejamiento.
  const {data:linkedDevices,error:linkedError}=await supabase.from("devices").select("id,owner_id,active,device_id,android_id_hash").eq("android_id_hash",androidHash).limit(2);
  if(linkedError)return response({error:"No se pudo comprobar la vinculación del dispositivo"},500);
  if(linkedDevices&&linkedDevices.length>1)return response({error:"Identidad Android duplicada. Contacta con soporte."},409);

  if(linkedDevices&&linkedDevices.length===1){
   device=linkedDevices[0];
   if(!device.active)return response({error:"Dispositivo desactivado"},403);
   const {error:keyError}=await supabase.from("devices").update({device_key_hash:await sha256(stableKey)}).eq("id",device.id);
   if(keyError)return response({error:"No se pudo recuperar la clave del dispositivo"},500);
  }else if(/^\d{4,6}$/.test(deviceId)&&/^\d{4,6}$/.test(deviceKey)){
   const {data:matches,error:lookupError}=await supabase.from("devices").select("id,owner_id,device_key_hash,active,device_id,android_id_hash").eq("device_id",deviceId).limit(2);
   if(lookupError||!matches||matches.length!==1||!matches[0].active)return response({error:"Dispositivo no válido o desactivado"},403);
   device=matches[0];
   if(await sha256(deviceKey)!==device.device_key_hash)return response({error:"Device KEY incorrecta"},403);
   if(device.android_id_hash&&device.android_id_hash!==androidHash)return response({error:"Este dispositivo ya está vinculado a otro equipo"},403);
   const {error:bindError}=await supabase.from("devices").update({android_id_hash:androidHash,device_key_hash:await sha256(stableKey)}).eq("id",device.id);
   if(bindError){console.error("Error vinculando dispositivo:",bindError);return response({error:"No se pudo guardar la identidad permanente"},500);}
  }else{
   return response({error:"Este dispositivo aún no está vinculado. Introduce el código de vinculación de CUENTA en el portal web y vuelve a RECARGAR PORTAL."},403);
  }

  const {data:playlists,error:playlistError}=await supabase.from("playlists").select("id, playlist_name, playlist_url, playlist_type, xtream_server, xtream_username, xtream_password, is_default, pin_hash").eq("device_id",device.id).eq("active",true).order("is_default",{ascending:false}).order("created_at",{ascending:true});
  if(playlistError){console.error("Error leyendo listas:",playlistError);return response({error:"No se pudieron leer las listas asignadas"},500);}
  if(!playlists||playlists.length===0)return response({error:"No hay ninguna lista asignada a este dispositivo"},404);
  const {data:settings,error:settingsError}=await supabase.from("app_settings").select("epg_url").eq("owner_id",device.owner_id).maybeSingle();
  if(settingsError)console.error("Error leyendo configuración EPG:",settingsError);
  const primary=playlists.find(p=>p.is_default)||playlists[0];
  const protectedByPin=Boolean(primary.pin_hash);
  const resolvePlaylistUrl=(p:any)=>{
   if((p.playlist_type||"m3u")==="m3u")return p.playlist_url||"";
   try{
    const endpoint=new URL(p.xtream_server);
    endpoint.pathname=endpoint.pathname.replace(/\/+$/,"")+"/get.php";
    endpoint.search=new URLSearchParams({username:p.xtream_username||"",password:p.xtream_password||"",type:"m3u_plus",output:"ts"}).toString();
    return endpoint.toString();
   }catch{return "";}
  };
  const normalized=playlists.map(p=>({id:p.id,name:p.playlist_name,type:p.playlist_type||"m3u",url:resolvePlaylistUrl(p),is_default:Boolean(p.is_default),pin_protected:Boolean(p.pin_hash)}));
  const primaryUrl=resolvePlaylistUrl(primary);
  if(!primaryUrl)return response({error:"La lista principal no tiene una URL M3U válida. Revisa los datos del proveedor."},422);
  return response({device_id:device.device_id,device_key:stableKey,pin_required:false,pin_protected:protectedByPin,playlists:normalized,playlist_name:primary.playlist_name,playlist_url:primaryUrl,playlist_type:primary.playlist_type||"m3u",xtream_server:primary.xtream_server||"",xtream_username:primary.xtream_username||"",xtream_password:primary.xtream_password||"",epg_url:settings?.epg_url??""});
 }catch(error){console.error("Error interno:",error);return response({error:"Error interno del servidor"},500);}
});
