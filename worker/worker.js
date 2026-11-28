const REDIRECT = "https://tiktok-callback.myshuruhat.workers.dev/callback";
const SCOPES = "user.info.basic,user.info.profile,user.info.stats,video.list";
const API = "https://open.tiktokapis.com/v2";
const VF = "id,title,create_time,duration,cover_image_url,share_url,view_count,like_count,comment_count,share_count";
let ready = false;

async function init(env) {
  if (ready) return;
  await env.DB.batch([
    env.DB.prepare("CREATE TABLE IF NOT EXISTS tokens (id INTEGER PRIMARY KEY, access TEXT, refresh TEXT, expires INTEGER)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS videos (id TEXT PRIMARY KEY, title TEXT, created INTEGER, duration INTEGER, cover TEXT, url TEXT)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS snaps (vid TEXT, ts INTEGER, views INTEGER, likes INTEGER, comments INTEGER, shares INTEGER)"),
    env.DB.prepare("CREATE TABLE IF NOT EXISTS acct (ts INTEGER, followers INTEGER, likes INTEGER, videos INTEGER, name TEXT)"),
    env.DB.prepare("CREATE INDEX IF NOT EXISTS idx_snaps_ts ON snaps (ts)"),
  ]);
  ready = true;
}

function tokenCall(env, params) {
  return fetch(API + "/oauth/token/", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ client_key: env.CLIENT_KEY, client_secret: env.CLIENT_SECRET, ...params }),
  }).then((r) => r.json());
}

async function saveToken(env, t, oldRefresh) {
  const exp = Math.floor(Date.now() / 1000) + (t.expires_in || 86400) - 120;
  await env.DB.prepare("INSERT OR REPLACE INTO tokens (id, access, refresh, expires) VALUES (1, ?, ?, ?)")
    .bind(t.access_token, t.refresh_token || oldRefresh || "", exp).run();
}

async function getAccess(env) {
  const row = await env.DB.prepare("SELECT * FROM tokens WHERE id = 1").first();
  if (!row) return null;
  if (row.expires > Math.floor(Date.now() / 1000)) return row.access;
  const t = await tokenCall(env, { grant_type: "refresh_token", refresh_token: row.refresh });
  if (!t.access_token) return null;
  await saveToken(env, t, row.refresh);
  return t.access_token;
}

async function sync(env) {
  const at = await getAccess(env);
  if (!at) return "no token";
  const h = { Authorization: "Bearer " + at };
  const ts = Math.floor(Date.now() / 1000);
  const st = [];
  const u = await fetch(API + "/user/info/?fields=open_id,display_name,follower_count,likes_count,video_count", { headers: h }).then((r) => r.json());
  const us = u.data && u.data.user;
  if (us) {
    st.push(env.DB.prepare("INSERT INTO acct (ts, followers, likes, videos, name) VALUES (?, ?, ?, ?, ?)")
      .bind(ts, us.follower_count || 0, us.likes_count || 0, us.video_count || 0, us.display_name || ""));
  }
  let cursor = null, more = true, pages = 0;
  while (more && pages < 5) {
    const body = { max_count: 20 };
    if (cursor) body.cursor = cursor;
    const v = await fetch(API + "/video/list/?fields=" + VF, {
      method: "POST",
      headers: { ...h, "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }).then((r) => r.json());
    const d = v.data;
    if (!d) break;
    for (const x of d.videos || []) {
      st.push(env.DB.prepare("INSERT OR REPLACE INTO videos (id, title, created, duration, cover, url) VALUES (?, ?, ?, ?, ?, ?)")
        .bind(String(x.id), x.title || "", x.create_time || 0, x.duration || 0, x.cover_image_url || "", x.share_url || ""));
      st.push(env.DB.prepare("INSERT INTO snaps (vid, ts, views, likes, comments, shares) VALUES (?, ?, ?, ?, ?, ?)")
        .bind(String(x.id), ts, x.view_count || 0, x.like_count || 0, x.comment_count || 0, x.share_count || 0));
    }
    more = d.has_more;
    cursor = d.cursor;
    pages++;
  }
  for (let i = 0; i < st.length; i += 50) await env.DB.batch(st.slice(i, i + 50));
  return "ok";
}

const PAGE = `<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>5al</title><style>
:root{--bg:#f5f5f7;--c:#fff;--t:#111;--m:#777;--b:#e3e3e8;--a:#fe2c55}
@media(prefers-color-scheme:dark){:root{--bg:#111;--c:#1c1c1e;--t:#f2f2f2;--m:#999;--b:#2c2c2e}}
body{margin:0;padding:14px 14px 80px;background:var(--bg);color:var(--t);font-family:system-ui,sans-serif}
h1{font-size:20px;margin:4px 0 12px}h2{font-size:15px;margin:16px 0 8px}
.g{display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:10px}
.c{background:var(--c);border:1px solid var(--b);border-radius:10px;padding:10px}
.c small{display:block;color:var(--m);font-size:12px}.c b{font-size:20px}
.m{color:var(--m);font-size:12px}.up{color:#1a9d4a;font-size:12px}.dn{color:#d33;font-size:12px}
input,select{width:100%;box-sizing:border-box;padding:10px;margin-bottom:8px;border-radius:8px;border:1px solid var(--b);background:var(--c);color:var(--t);font-size:14px}
.r{display:flex;gap:10px;align-items:center;background:var(--c);border:1px solid var(--b);border-radius:10px;padding:8px;margin-bottom:8px}
.r img,.ph{width:48px;height:64px;border-radius:6px;object-fit:cover;background:var(--b)}
.t{flex:1;min-width:0}.n{font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.s{font-size:12px;color:var(--m);margin-top:4px}
.al{background:#fff3d6;color:#7a5200;border-radius:10px;padding:10px;margin:10px 0;font-size:13px}
#d{position:fixed;inset:0;z-index:20;background:var(--bg);padding:14px;overflow:auto}
button,a.o{background:var(--a);color:#fff;border:0;border-radius:8px;padding:10px 14px;text-decoration:none;display:inline-block;font-size:14px}
.nav{position:fixed;bottom:0;left:0;right:0;z-index:10;display:flex;background:var(--c);border-top:1px solid var(--b)}
.nav button{flex:1;background:none;color:var(--m);border-radius:0;padding:14px 0;font-size:12px}.nav button.on{color:var(--a);font-weight:bold}
</style></head><body><div id="app">جاري التحميل...</div><div id="d" style="display:none"></div>
<div class="nav"><button data-t="home" onclick="go('home')">الرئيسية</button><button data-t="videos" onclick="go('videos')">الفيديوهات</button><button data-t="analysis" onclick="go('analysis')">التحليل</button><button data-t="alerts" onclick="go('alerts')">التنبيهات</button></div>
<script>
var D=null,V=[],T="home";
function $(i){return document.getElementById(i)}
function n(x){x=x||0;return x>=1e6?(x/1e6).toFixed(1)+"M":x>=1e3?(x/1e3).toFixed(1)+"K":""+x}
function esc(s){return String(s==null?"":s).replace(/[&<>"]/g,function(c){return{"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]})}
function dl(x){return x>0?'<span class="up">+'+n(x)+'</span>':x<0?'<span class="dn">'+n(x)+'</span>':'<span class="m">0</span>'}
function card(a,b,c){return '<div class="c"><small>'+a+'</small><b>'+b+'</b><div>'+(c||"")+'</div></div>'}
function gain(v,secs,k){var h=v.h;if(h.length<2)return 0;var l=h[h.length-1],b=h[0],t=l.ts-secs;for(var i=0;i<h.length;i++){if(h[i].ts<=t)b=h[i]}return (l[k]||0)-(b[k]||0)}
function ad(k,secs){var A=D.acct;if(A.length<2)return 0;var l=A[A.length-1],b=A[0],t=l.ts-secs;for(var i=0;i<A.length;i++){if(A[i].ts<=t)b=A[i]}return (l[k]||0)-(b[k]||0)}
function alerts(){var a=[];V.forEach(function(v){var g=gain(v,86400,"views"),b=v.views-g;if(g>=100&&(g>=1000||g>=b*0.5))a.push({v:v,g:g,s:gain(v,86400,"shares")})});return a.sort(function(x,y){return y.g-x.g})}
function row(v){var im=v.cover?'<img src="'+esc(v.cover)+'">':'<div class="ph"></div>';return '<div class="r" onclick="show('+V.indexOf(v)+')">'+im+'<div class="t"><div class="n">'+esc(v.title||"بدون عنوان")+'</div><div class="s">'+n(v.views)+' مشاهدة · '+n(v.likes)+' إعجاب · '+n(v.shares)+' مشاركة</div><div class="s">آخر 24 ساعة: '+dl(gain(v,86400,"views"))+'</div></div></div>'}
function home(){
 var A=D.acct,la=A[A.length-1]||{},tv=0,ts=0,dv=0,dsh=0;
 V.forEach(function(v){tv+=v.views;ts+=v.shares;dv+=gain(v,604800,"views");dsh+=gain(v,604800,"shares")});
 var al=alerts();
 var s='<h1>'+esc(la.name||"")+'</h1><div class="g">'+card("المتابعين",n(la.followers),dl(ad("followers",604800)))+card("الإعجابات",n(la.likes),dl(ad("likes",604800)))+card("المشاهدات",n(tv),dl(dv))+card("المشاركات",n(ts),dl(dsh))+'</div><div class="m">التغيير آخر 7 أيام (أو منذ بدء التسجيل)</div>';
 if(al.length)s+='<div class="al">'+esc(al[0].v.title||"فيديو")+' ينتشر: +'+n(al[0].g)+' مشاهدة آخر 24 ساعة</div>';
 s+='<h2>آخر الفيديوهات</h2>'+V.slice(0,5).map(row).join("")+'<button onclick="rf()">تحديث الآن</button>';
 return s}
function vids(){return '<h1>الفيديوهات</h1><input id="q" placeholder="بحث في الفيديوهات"><select id="s"><option value="date">الأحدث</option><option value="views">الأكثر مشاهدة</option><option value="likes">الأكثر إعجاباً</option><option value="shares">الأكثر مشاركة</option></select><div id="l"></div>'}
function list(){var q=$("q").value.toLowerCase(),s=$("s").value;
 var a=V.filter(function(v){return (v.title||"").toLowerCase().indexOf(q)>-1});
 a.sort(function(x,y){return s=="date"?y.created-x.created:y[s]-x[s]});
 $("l").innerHTML=a.map(row).join("")||'<div class="m">لا توجد نتائج</div>'}
function analysis(){
 var a=V.map(function(v){return{v:v,r:v.views?(v.likes+v.comments+v.shares)/v.views*100:0}}).sort(function(x,y){return y.r-x.r});
 var hr={};V.forEach(function(v){var k=new Date(v.created*1000).getHours();(hr[k]=hr[k]||[]).push(v.views)});
 var best=null,bv=-1;for(var k in hr){var av=hr[k].reduce(function(x,y){return x+y},0)/hr[k].length;if(av>bv){bv=av;best=k}}
 var s='<h1>التحليل</h1><h2>نسبة التفاعل لكل فيديو</h2>'+a.map(function(o){return '<div class="r"><div class="t"><div class="n">'+esc(o.v.title||"")+'</div><div class="s">'+o.r.toFixed(2)+'% (إعجاب + تعليق + مشاركة مقسوم على المشاهدات)</div></div></div>'}).join("");
 if(best!==null)s+='<h2>أفضل ساعة نشر</h2><div class="c"><b>'+best+':00</b><small>متوسط '+n(Math.round(bv))+' مشاهدة للفيديوهات المنشورة بهالساعة. العينة صغيرة وتدق مع زيادة الفيديوهات.</small></div>';
 return s}
function alertsTab(){var al=alerts();return '<h1>التنبيهات</h1>'+(al.map(function(o){return '<div class="al" onclick="show('+V.indexOf(o.v)+')">'+esc(o.v.title||"")+'<br>+'+n(o.g)+' مشاهدة، +'+n(o.s)+' مشاركة آخر 24 ساعة</div>'}).join("")||'<div class="m">ما فيه فيديو ينتشر الحين. يطلع تنبيه إذا زادت مشاهدات فيديو 1000 أو 50% خلال 24 ساعة.</div>')}
function chart(pts,color){
 if(pts.length<2)return '<div class="m">يحتاج ساعتين من البيانات عشان يبان الرسم</div>';
 var x0=pts[0].t,x1=pts[pts.length-1].t,mn=Infinity,mx=-Infinity;
 pts.forEach(function(p){mn=Math.min(mn,p.v);mx=Math.max(mx,p.v)});
 if(mx==mn)mx=mn+1;
 var s=pts.map(function(p){return ((p.t-x0)/(x1-x0||1)*300).toFixed(1)+","+(95-(p.v-mn)/(mx-mn)*90).toFixed(1)}).join(" ");
 return '<svg viewBox="0 0 300 100" width="100%" height="110"><polyline points="'+s+'" fill="none" stroke="'+color+'" stroke-width="2"/></svg><div class="m">من '+n(mn)+' إلى '+n(mx)+'</div>'}
function show(i){
 var v=V[i],vw=v.views;
 function p(x){return vw?(x/vw*100).toFixed(2)+"%":"-"}
 var vp=v.h.map(function(s){return{t:s.ts,v:s.views}}),sp=v.h.map(function(s){return{t:s.ts,v:s.shares}});
 var d=$("d");d.style.display="block";
 d.innerHTML='<button onclick="hide()">رجوع</button><h1 style="margin-top:12px">'+esc(v.title)+'</h1><div class="g">'+card("المشاهدات",vw.toLocaleString(),dl(gain(v,86400,"views"))+" آخر 24 ساعة")+card("الإعجابات",v.likes.toLocaleString(),p(v.likes))+card("التعليقات",v.comments.toLocaleString(),p(v.comments))+card("المشاركات",v.shares.toLocaleString(),p(v.shares))+card("المدة",v.duration+" ث")+card("التاريخ",new Date(v.created*1000).toLocaleDateString("ar"))+'</div><h2>نمو المشاهدات</h2>'+chart(vp,"#378ADD")+'<h2>نمو المشاركات</h2>'+chart(sp,"#fe2c55")+(v.url?'<p><a class="o" href="'+esc(v.url)+'">فتح في تيك توك</a></p>':"")}
function hide(){$("d").style.display="none"}
function go(t){T=t;if(D)render()}
function render(){
 var b=document.querySelectorAll(".nav button");for(var i=0;i<b.length;i++){b[i].className=b[i].getAttribute("data-t")==T?"on":""}
 if(!D.has){$("app").innerHTML='<h1>5al</h1><p class="m">سجّل دخولك بتيك توك أول مرة لبدء حفظ الأرقام.</p><a class="o" href="/login">تسجيل الدخول</a>';return}
 var f={home:home,videos:vids,analysis:analysis,alerts:alertsTab};
 $("app").innerHTML=f[T]();
 if(T=="videos"){$("q").oninput=list;$("s").onchange=list;list()}
}
function load(){fetch("/api/data").then(function(r){return r.json()}).then(function(d){
 D=d;var by={};d.snaps.forEach(function(s){(by[s.vid]=by[s.vid]||[]).push(s)});
 V=d.videos.map(function(v){v.h=by[v.id]||[];var l=v.h[v.h.length-1]||{};v.views=l.views||0;v.likes=l.likes||0;v.comments=l.comments||0;v.shares=l.shares||0;return v});
 render()}).catch(function(e){$("app").innerHTML="خطأ: "+e})}
function rf(){$("app").innerHTML="جاري التحديث...";fetch("/sync").then(load)}
load();
</script></body></html>`;

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    await init(env);

    if (url.pathname === "/login") {
      const p = new URLSearchParams({
        client_key: env.CLIENT_KEY,
        scope: SCOPES,
        response_type: "code",
        redirect_uri: REDIRECT,
        state: "x1",
      });
      return Response.redirect("https://www.tiktok.com/v2/auth/authorize/?" + p.toString(), 302);
    }

    if (url.pathname === "/callback") {
      const code = url.searchParams.get("code");
      if (!code) return new Response("no code: " + (url.searchParams.get("error_description") || ""));
      const t = await tokenCall(env, { code: code, grant_type: "authorization_code", redirect_uri: REDIRECT });
      if (!t.access_token) return new Response("token error:\n" + JSON.stringify(t, null, 2));
      await saveToken(env, t, "");
      try { await sync(env); } catch (e) {}
      return Response.redirect(url.origin + "/", 302);
    }

    if (url.pathname === "/sync") {
      let r = "";
      try { r = await sync(env); } catch (e) { r = "error " + e; }
      return new Response(r);
    }

    if (url.pathname === "/api/data") {
      const since = Math.floor(Date.now() / 1000) - 14 * 86400;
      const tk = await env.DB.prepare("SELECT id FROM tokens WHERE id = 1").first();
      const a = await env.DB.prepare("SELECT * FROM acct WHERE ts > ? ORDER BY ts").bind(since).all();
      const v = await env.DB.prepare("SELECT * FROM videos ORDER BY created DESC").all();
      const s = await env.DB.prepare("SELECT vid, ts, views, likes, comments, shares FROM snaps WHERE ts > ? ORDER BY ts").bind(since).all();
      return new Response(JSON.stringify({ has: !!tk, acct: a.results, videos: v.results, snaps: s.results }), {
        headers: { "content-type": "application/json", "cache-control": "no-store" },
      });
    }

    return new Response(PAGE, { headers: { "content-type": "text/html; charset=utf-8" } });
  },

  async scheduled(event, env, ctx) {
    ctx.waitUntil((async () => {
      await init(env);
      await sync(env);
    })());
  },
};
