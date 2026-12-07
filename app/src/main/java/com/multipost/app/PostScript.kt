package com.multipost.app

// Profile post automation: location -> caption -> photos -> Post
object PostScript {
    val JS = """
(function(){
if(window.__lfy)return;window.__lfy=true;
var B=window.ListifyBridge,TAB=window.__LFY_TAB||0,D={};
try{D=JSON.parse(B.getData());}catch(e){}
try{Object.defineProperty(document,'visibilityState',{get:function(){return 'visible'},configurable:true});Object.defineProperty(document,'hidden',{get:function(){return false},configurable:true});}catch(e){}
function sleep(ms){return new Promise(function(r,j){setTimeout(function(){if(window.__lfyStop){j(new Error("stopped"));}else{r();}},ms);})}
function hs(a,b){return sleep(Math.floor(Math.random()*(b-a+1))+a)}
function prog(m){try{B.progress(TAB,m)}catch(e){}}
function fail(m){try{B.fail(TAB,m);}catch(e){try{B.progress(TAB,m);B.done(TAB,false);}catch(x){}}}
function vis(el){return !!el&&el.offsetParent!==null&&el.getBoundingClientRect().width>0;}
function txt(el){return (el.innerText||el.textContent||'').replace(/\u2019/g,"'").trim();}
function off(el){return !!el&&(el.getAttribute('aria-disabled')==='true'||el.disabled===true);}

function findClickable(label,exact){
 var l=label.toLowerCase(),c=document.querySelectorAll('div[role="button"],button,span[role="button"],a[role="button"],div[role="menuitem"]');
 for(var i=0;i<c.length;i++){var el=c[i];if(!vis(el))continue;
  var t=txt(el).toLowerCase(),a=(el.getAttribute('aria-label')||'').replace(/\u2019/g,"'").toLowerCase();
  if(exact?(t===l||a===l):(t.indexOf(l)===0||a.indexOf(l)===0))return el;}
 return null;
}
var ROOT=null;
function R(){return (ROOT&&ROOT.isConnected)?ROOT:document;}
function inTop(el){return !!(el.closest&&el.closest('[role="banner"],[role="navigation"]'));}
function findLocBtn(){
 var c=R().querySelectorAll('div[role="button"],button,span[role="button"],a[role="button"],div[role="menuitem"],[aria-label]'),i,best=null;
 for(i=0;i<c.length;i++){var el=c[i];
  if(!vis(el)||el.tagName==='INPUT'||el.getAttribute('contenteditable')==='true'||el.getAttribute('role')==='textbox')continue;
  var a=(el.getAttribute('aria-label')||'').replace(/\u2019/g,"'").toLowerCase().trim(),t=txt(el).toLowerCase();
  var lab=a||t;
  if(!lab||lab.length>40)continue;
  if(/\b(location|check.?in)\b/.test(lab)||/\b(location|check.?in)\b/.test(t.length<=40?t:'')){
   var isBtn=el.getAttribute('role')==='button'||el.tagName==='BUTTON';
   if(isBtn)return el;
   if(!best)best=el;
  }
 }
 return best;
}
function btnLabels(){
 var c=R().querySelectorAll('div[role="button"],button,[aria-label]'),o=[],seen={};
 for(var i=0;i<c.length&&o.length<25;i++){var el=c[i];if(!vis(el))continue;
  var a=(el.getAttribute('aria-label')||txt(el)||'').trim().slice(0,25);
  if(a&&!seen[a]){seen[a]=1;o.push(a);}}
 return o.join(' | ');
}
async function realClick(el){
 el.scrollIntoView({block:'center'});await sleep(300);
 var r=el.getBoundingClientRect(),o={bubbles:true,cancelable:true,view:window,clientX:r.left+r.width/2,clientY:r.top+r.height/2};
 el.dispatchEvent(new PointerEvent('pointerdown',Object.assign({isPrimary:true},o)));el.dispatchEvent(new MouseEvent('mousedown',o));
 el.dispatchEvent(new PointerEvent('pointerup',Object.assign({isPrimary:true},o)));el.dispatchEvent(new MouseEvent('mouseup',o));el.click();
}
async function tapEl(el){
 el.scrollIntoView({block:'center'});await sleep(250);
 var vv=window.visualViewport,iw=vv?vv.width:window.innerWidth,ih=vv?vv.height:window.innerHeight;
 var ox=vv?vv.offsetLeft:0,oy=vv?vv.offsetTop:0;
 var r=el.getBoundingClientRect();
 var l=Math.max(r.left-ox,2),rt=Math.min(r.right-ox,iw-2),t=Math.max(r.top-oy,2),b=Math.min(r.bottom-oy,ih-2);
 if(rt<=l||b<=t){await realClick(el);return;}
 var ok=false;
 try{ok=B.tap(TAB,(l+rt)/2,(t+b)/2,iw);}catch(e){}
 if(!ok){await realClick(el);return;}
 await sleep(400);
}
function findEditor(){
 var els=document.querySelectorAll('div[role="textbox"][contenteditable="true"]'),fallback=null,i;
 var hasCreate=/create post/i.test(document.body.innerText||'');
 for(i=0;i<els.length;i++){
  if(!vis(els[i]))continue;
  var a=(els[i].getAttribute('aria-label')||'').toLowerCase();
  if(/comment|reply/.test(a))continue;
  if(/mind|post|write something/.test(a))return els[i];
  if(!fallback)fallback=els[i];
 }
 return hasCreate?fallback:null;
}

var COUNTRY={"united kingdom":["uk","united kingdom","england","scotland","wales","northern ireland"],"uk":["uk","united kingdom","england","scotland","wales"],"united states":["usa","us","united states"],"usa":["usa","us","united states"],"pakistan":["pakistan"],"canada":["canada"],"australia":["australia"]};
function pickBest(options,typed){
 var norm=function(t){return (t||'').toLowerCase().replace(/\s+/g,' ').trim();};
 var parts=norm(typed).split(',').map(function(p){return p.trim();}).filter(Boolean);
 var city=parts[0]||'',country=parts.length>1?parts[parts.length-1]:'';
 var texts=options.map(function(o){return norm(o.innerText);});
 var top=Math.min(3,texts.length),i,w;
 for(i=0;i<top;i++){if(city&&texts[i].indexOf(city)>-1)return i;}
 if(country){var words=COUNTRY[country]||[country];
  for(i=0;i<texts.length;i++){for(w=0;w<words.length;w++){if(new RegExp("\\b"+words[w]+"\\b").test(texts[i]))return i;}}}
 return 0;
}
function locInput(){
 var c=R().querySelectorAll('input[type="search"],input[type="text"],input:not([type])');
 for(var i=0;i<c.length;i++){var el=c[i];if(!vis(el)||inTop(el))continue;
  var h=((el.getAttribute('placeholder')||'')+' '+(el.getAttribute('aria-label')||'')).toLowerCase();
  if(/search facebook|search messenger/.test(h))continue;
  if(/loc|where|search|city|place/.test(h))return el;}
 return null;
}
function locOptions(inp){
 var ir=inp.getBoundingClientRect();
 var c=document.querySelectorAll('[role="option"],[role="radio"],[role="menuitemradio"],[role="listitem"],li,div[role="button"],a[role="link"]');
 var out=[];
 for(var i=0;i<c.length;i++){var el=c[i];if(!vis(el)||el.contains(inp))continue;
  var r=el.getBoundingClientRect(),t=(el.innerText||'').trim();
  if(r.top>=ir.bottom-4&&r.width>100&&t.length>1&&t.length<160)out.push(el);}
 return out;
}
function chooseOption(cand,name){
 var parts=name.toLowerCase().split(',').map(function(p){return p.trim();}).filter(Boolean);
 if(parts.length>1){
  var country=parts[parts.length-1],words=COUNTRY[country]||[country];
  for(var i=0;i<cand.length;i++){var tx=(cand[i].innerText||'').toLowerCase();
   for(var w=0;w<words.length;w++){if(new RegExp("\\b"+words[w]+"\\b").test(tx))return i;}}
 }
 return 0;
}
function locationDone(){return !locInput();}
async function typeSearch(inp,val){
 inp.focus();await sleep(200);
 try{document.execCommand('selectAll',false,null);document.execCommand('delete',false,null);document.execCommand('insertText',false,val);}catch(e){}
 if((inp.value||'')!==val){
  var set=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
  set.call(inp,val);inp.dispatchEvent(new Event('input',{bubbles:true}));
 }
 inp.dispatchEvent(new Event('change',{bubbles:true}));
}
async function clearExtras(ed){
 var removed=0,k,i;
 for(k=0;k<12;k++){
  var hit=null,c=R().querySelectorAll('[aria-label]');
  for(i=0;i<c.length;i++){var el=c[i];
   if(!vis(el))continue;
   var a=(el.getAttribute('aria-label')||'').toLowerCase().trim();
   if(/^remove(\b|$)/.test(a)&&!el.contains(ed)){hit=el;break;}
  }
  if(!hit){
   // a WhatsApp (or similar) chip: click the small X inside the same chip
   var all=R().querySelectorAll('div,span,a,button');
   for(i=0;i<all.length&&!hit;i++){
    var e2=all[i];
    if(!vis(e2)||e2.contains(ed)||ed.contains(e2))continue;
    var t=txt(e2).toLowerCase();
    if(t.length>0&&t.length<40&&t.indexOf('whatsapp')>-1&&e2.children.length<4){
     var box=e2,n=0;
     while(box&&n<4&&box!==R()&&!box.contains(ed)){
      var xs=box.querySelectorAll('[aria-label],[role="button"]');
      for(var j=0;j<xs.length;j++){
       var xl=(xs[j].getAttribute('aria-label')||txt(xs[j])||'').toLowerCase().trim();
       if(vis(xs[j])&&(/^(remove|close|delete|dismiss|cancel)\b/.test(xl)||xl==='x'||xl==='\u00d7'||xl==='\u2715')){hit=xs[j];break;}
      }
      if(hit)break;
      box=box.parentElement;n++;
     }
    }
   }
  }
  if(!hit)break;
  await tapEl(hit);removed++;await sleep(500);
 }
 return removed;
}
async function openMore(){
 var c=R().querySelectorAll('[aria-label],[role="button"]'),i;
 for(i=0;i<c.length;i++){var el=c[i];if(!vis(el)||inTop(el))continue;
  var a=(el.getAttribute('aria-label')||'').toLowerCase().trim();
  if(/^(more|see more|more options|add to your post)$/.test(a)||/^(\u2026|\.\.\.|\u22ef)$/.test(txt(el))){await tapEl(el);await sleep(700);return true;}
 }
 return false;
}
async function setLocation(name){
 var parts=name.split(',').map(function(p){return p.trim();}).filter(Boolean);
 var city=(parts[0]||name).toLowerCase(),queries=[name],i,picked=false;
 if(parts.length>1)queries.push(parts[0]);
 for(var attempt=0;attempt<3;attempt++){
  if(!locInput()){
   var pill=null;
   for(i=0;i<8;i++){pill=findLocBtn();if(pill)break;await sleep(400);}
   if(!pill&&await openMore()){
    for(i=0;i<8;i++){pill=findLocBtn();if(pill)break;await sleep(400);}
   }
   if(!pill){
    if(picked)return true;
    prog('Location icon not found. Buttons: '+btnLabels());
    return false;
   }
   await tapEl(pill);await sleep(1000);
   // some accounts show a small menu first (e.g. Check in) - open it if the search box did not appear
   if(!locInput()){
    var again=findLocBtn();
    if(again&&again!==pill){await tapEl(again);await sleep(1000);}
   }
  }
  var inp=null;
  for(i=0;i<20;i++){inp=locInput();if(inp)break;await sleep(400);}
  if(!inp)continue;
  for(var qi=0;qi<queries.length;qi++){
   inp=locInput();if(!inp)break;
   await typeSearch(inp,queries[qi]);
   var cand=[];
   for(i=0;i<20;i++){
    await sleep(400);
    cand=locOptions(inp).filter(function(o){return (o.innerText||'').toLowerCase().indexOf(city)>-1;});
    if(cand.length)break;
   }
   if(!cand.length)continue;
   var idx=chooseOption(cand,name);
   await tapEl(cand[idx]);picked=true;await sleep(800);
   for(i=0;i<10;i++){if(locationDone())return true;await sleep(400);}
  }
 }
 return locationDone()&&picked;
}

async function setText(text){
 var ed=null,i;
 for(i=0;i<20;i++){ed=findEditor();if(ed)break;await sleep(400);}
 if(!ed)return false;
 ed.scrollIntoView({block:'center'});ed.focus();await sleep(300);
 try{var dt=new DataTransfer();dt.setData('text/plain',text);ed.dispatchEvent(new ClipboardEvent('paste',{clipboardData:dt,bubbles:true,cancelable:true}));}catch(e){}
 await sleep(700);
 if(txt(ed).length<2){ed.focus();document.execCommand('insertText',false,text);await sleep(600);}
 if(txt(ed).length>0){
  // a trailing space closes the hashtag/mention suggestion list
  ed.focus();document.execCommand('insertText',false,' ');await sleep(500);
  return true;
 }
 return false;
}

function previewCount(){
 var r=R(),n=0,imgs=r.querySelectorAll('img'),i;
 for(i=0;i<imgs.length;i++){
  var im=imgs[i];if(inTop(im))continue;
  var src=im.src||'',bb=im.getBoundingClientRect();
  if((src.indexOf('blob:')===0&&bb.width>=40)||(bb.width>=100&&bb.height>=100))n++;
 }
 n+=r.querySelectorAll('[aria-label*="Remove photo" i],[aria-label*="Remove image" i],[aria-label*="Remove video" i],[aria-label*="Remove attachment" i]').length;
 return n;
}
function findPhotoInput(){
 var all=document.querySelectorAll('input[type="file"]'),good=[],i;
 for(i=0;i<all.length;i++){var ac=(all[i].accept||'');if(ac.indexOf('image')>-1||ac.indexOf('video')>-1||all[i].hasAttribute('multiple'))good.push(all[i]);}
 if(!good.length)return null;
 var ed=findEditor();
 if(ed){var p=ed;for(var d=0;d<25&&p;d++){for(i=0;i<good.length;i++){if(p.contains(good[i]))return good[i];}p=p.parentElement;}}
 return good[good.length-1];
}
function findPhotoBtn(){
 var c=R().querySelectorAll('[aria-label],[role="button"]'),best=null,i;
 for(i=0;i<c.length;i++){var el=c[i];if(!vis(el)||inTop(el)||el.tagName==='INPUT')continue;
  var a=(el.getAttribute('aria-label')||'').toLowerCase().trim();
  if(/^(photo\/video|photo|photos|photos\/videos|add photos?(\/videos?)?)$/.test(a)){
   if(el.getAttribute('role')==='button'||el.tagName==='BUTTON')return el;
   if(!best)best=el;
  }
 }
 return best;
}
async function addPhotos(){
 var n=0;try{n=B.imageCount();}catch(e){}
 if(n<1)return true;
 var m=Math.max(1,Math.min(10,D.photosPerPost||1)),files=[],j,q;
 for(j=0;j<m;j++){
  var idx=(TAB*m+j)%n,b=atob(B.getImage(idx)),u=new Uint8Array(b.length);
  for(q=0;q<b.length;q++)u[q]=b.charCodeAt(q);
  files.push(new File([u],'post_'+(TAB+1)+'_'+(j+1)+'.jpg',{type:'image/jpeg'}));
 }
 var before=previewCount();
 async function waitConfirm(sec){for(var w=0;w<sec*2;w++){await sleep(500);if(previewCount()>before)return true;}return false;}
 for(var attempt=0;attempt<2;attempt++){
  var inp=null;
  for(var k=0;k<4;k++){inp=findPhotoInput();if(inp)break;await sleep(400);}
  if(!inp){
   var pb=findPhotoBtn();
   if(pb){prog('Photo: opening photo area...');await tapEl(pb);await sleep(1000);}
   for(k=0;k<20;k++){inp=findPhotoInput();if(inp)break;await sleep(500);}
  }
  if(inp){
   var dt=new DataTransfer();files.forEach(function(f){dt.items.add(f);});
   inp.files=dt.files;
   inp.dispatchEvent(new Event('change',{bubbles:true}));inp.dispatchEvent(new Event('input',{bubbles:true}));
   if(await waitConfirm(10))return true;
  }
  prog('Photo: trying the picker...');
  var dz=findClickable('add photos',false);
  if(dz){
   try{B.armChooser(TAB);}catch(e){}
   await tapEl(dz);
   if(await waitConfirm(12))return true;
   try{B.disarmChooser(TAB);}catch(e){}
  }
 }
 return false;
}

function findBtn(re){
 var scopes=[R(),document],si,i,c,el,t,a;
 for(si=0;si<scopes.length;si++){
  c=scopes[si].querySelectorAll('div[role="button"],button,span[role="button"],a[role="button"]');
  var found=null;
  for(i=0;i<c.length;i++){el=c[i];if(!vis(el))continue;
   t=txt(el).toLowerCase().split('\n')[0].trim();a=(el.getAttribute('aria-label')||'').toLowerCase().trim();
   if(re.test(t)||re.test(a))found=el;
  }
  if(found)return found;
  c=scopes[si].querySelectorAll('[aria-label]');
  for(i=0;i<c.length;i++){el=c[i];if(!vis(el))continue;
   a=(el.getAttribute('aria-label')||'').toLowerCase().trim();
   if(re.test(a))return el;
  }
 }
 return null;
}
var RE_POST=/^(post|share now|publish)$/,RE_NEXT=/^next$/;
function findPostBtn(){return findBtn(RE_POST);}
function findNextBtn(){return findBtn(RE_NEXT);}
async function clickNext(){
 var nb=findNextBtn();
 if(!nb)return false;
 for(var m=0;m<3;m++){
  if(m===0)await tapEl(nb);
  else if(m===1)await realClick(nb);
  else{try{nb.click();}catch(e){}}
  for(var i=0;i<14;i++){
   await sleep(500);
   if(!findNextBtn()||findPostBtn())return true;
  }
  nb=findNextBtn();if(!nb)return true;
 }
 return false;
}
async function doPost(){
 var t0=Date.now(),clicks=0,nexted=0;
 while(Date.now()-t0<120000){
  var b=findPostBtn();
  if(b&&!off(b)){
   if(clicks>=2)break;clicks++;
   prog('Clicking Post...');
   await hs(300,600);await tapEl(b);
   for(var i=0;i<50;i++){await sleep(500);if(!findEditor())return true;}
   continue;
  }
  var nb=findNextBtn();
  if(nb&&!off(nb)&&nexted<3){nexted++;prog('Clicking Next...');await hs(300,600);await clickNext();await sleep(800);continue;}
  await sleep(500);
 }
 return false;
}

(async function(){
 try{
  await sleep(1500);
  prog('Opening composer...');
  var ed=null,i,rl=0;
  try{rl=parseInt(sessionStorage.getItem('__mpRl')||'0')||0;}catch(e){}
  for(i=0;i<100;i++){
   ed=findEditor();if(ed)break;
   var op=findClickable("what's on your mind",false);
   if(op){await tapEl(op);}
   else if(i===30&&rl<2){
    // page still showing grey placeholders: reload it (script restarts by itself after the reload)
    try{sessionStorage.setItem('__mpRl',String(rl+1));}catch(e){}
    prog('Page is not loading - reloading...');
    location.reload();
    await sleep(120000);return;
   }
   await sleep(1000);
  }
  if(!ed){fail('Composer not found - page did not load (check internet / login)');return;}
  ROOT=ed.closest('[role="dialog"]')||null;
  await hs(300,600);
  prog('Checking composer...');
  var rem=await clearExtras(ed);
  if(rem>0){prog('Removed '+rem+' extra item(s)');await hs(400,700);}
  ed=findEditor()||ed;
  prog('Photos...');
  var pok=await addPhotos();
  if(!pok){fail('Photo could not be added - NOT posted');return;}
  await hs(400,700);
  var caps=(D.description||'').split(/\n\s*-{3,}\s*\n/).map(function(c){return c.trim();}).filter(Boolean);
  if(caps.length){prog('Description...');await setText(caps[TAB%caps.length]);await hs(300,600);}
  if(D.locations&&D.locations.length>0){
   var loc=D.locations[TAB%D.locations.length];
   prog('Location: '+loc);
   var lok=await setLocation(loc);
   if(!lok){fail('Location could not be selected - this tab stopped');return;}
   prog('Location set');
   await hs(400,700);
  }
  await sleep(1200);
  var ok=false;
  if(D.autoPublish!==false){
   prog('Waiting for post turn...');
   var t0=Date.now();
   while(Date.now()-t0<300000){var got=false;try{got=B.tryLock(TAB);}catch(e){}if(got)break;await sleep(700);}
   prog('Posting...');
   ok=await doPost();
   try{B.unlock(TAB);}catch(e){}
  }
  if(!ok&&D.autoPublish!==false){fail('Next/Post failed. Buttons: '+btnLabels());return;}
  try{B.done(TAB,ok);}catch(e){}
 }catch(e){try{B.unlock(TAB);}catch(x){}}
})();
})();
"""
}
