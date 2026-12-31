"""Lokaler Testserver fuer DMC Stream (nur 127.0.0.1; der Emulator erreicht ihn ueber 10.0.2.2:8099)."""
import http.server, sys
PAGE = b"""<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width"><title>DMC Test</title>
<style>body{font:22px sans-serif;margin:0;height:2600px}button{position:absolute;width:300px;height:90px;font-size:24px}</style>
<button id=c style="left:490px;top:240px">Klick</button><button id=p style="left:60px;top:240px">Popup</button><button id=f style="left:900px;top:240px">Vollbild</button>
<video id=v muted loop style="position:absolute;left:440px;top:400px;width:400px;height:225px;background:#333"></video><p id=o>bereit</p>
<input id=q style="position:absolute;left:60px;top:120px;width:500px;height:60px;font-size:28px">
<script>const L=m=>fetch('/log?'+encodeURIComponent(m));q.oninput=()=>L('text='+q.value);q.onkeydown=e=>{if(e.key==='Enter')L('enter')};v.onplay=()=>L('play');v.onpause=()=>L('pause');v.onseeked=()=>L('seek');v.oncontextmenu=c.oncontextmenu=()=>L('kontextmenue');c.onclick=()=>L('klick trusted='+event.isTrusted);p.onclick=()=>L('popup='+(window.open('/zweite')?'offen':'blockiert'));
f.onclick=()=>v.requestFullscreen().then(()=>L('vollbild an'),e=>L('vollbild fehler '+e));document.onfullscreenchange=()=>L('fullscreen='+!!document.fullscreenElement);
addEventListener('scroll',()=>{clearTimeout(window.t);t=setTimeout(()=>L('scrollY='+Math.round(scrollY)),300)});
fetch('https://doubleclick.net/x',{mode:'no-cors'}).then(()=>L('tracker GELADEN'),()=>L('tracker blockiert'));document.cookie='dmc=1;max-age=9999';L('js ok cookie='+document.cookie);
const k=document.createElement('canvas');k.width=640;k.height=360;const x=k.getContext('2d');let n=0;const i=setInterval(()=>{x.fillStyle='hsl('+(n*9)+',80%,40%)';x.fillRect(0,0,640,360);x.fillStyle='#fff';x.font='90px sans-serif';x.fillText('DMC '+n++,150,210)},33);
const r=new MediaRecorder(k.captureStream(30)),d=[];r.ondataavailable=e=>d.push(e.data);r.onstop=()=>{clearInterval(i);v.src=URL.createObjectURL(new Blob(d,{type:r.mimeType}));v.play().then(()=>setTimeout(()=>L('video laeuft t='+v.currentTime.toFixed(1)+' '+v.videoWidth+'x'+v.videoHeight+' '+r.mimeType),1500),e=>L('video fehler '+e))};r.start();setTimeout(()=>r.stop(),2000);
</script>"""
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        if s.path.startswith("/log?"):
            from urllib.parse import unquote; print("LOG", unquote(s.path[5:]), flush=True); body = b"ok"
        else: body = PAGE if s.path == "/" else b"<title>Zweite</title><h1>Zweite Seite</h1>"; print("GET", s.path, flush=True)
        s.send_response(200); s.send_header("Content-Type", "text/html; charset=utf-8"); s.send_header("Content-Length", str(len(body))); s.end_headers(); s.wfile.write(body)
    def log_message(s, *a): pass
http.server.ThreadingHTTPServer(("127.0.0.1", 8099), H).serve_forever()
