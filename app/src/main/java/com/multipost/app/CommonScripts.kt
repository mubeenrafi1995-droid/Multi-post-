package com.multipost.app

// Shared JS: long press on any image to save it to the gallery
object CommonScripts {
    val LONGPRESS = """
(function(){
if(window.__mfbLP||!window.MfbSaver)return;window.__mfbLP=true;
var timer=null,sx=0,sy=0;
function urlAt(x,y){
 var els=document.elementsFromPoint?document.elementsFromPoint(x,y):[];
 for(var i=0;i<els.length;i++){
  var el=els[i],r=el.getBoundingClientRect();
  if(r.width<80||r.height<80)continue;
  if(el.tagName==='IMG'&&(el.currentSrc||el.src))return el.currentSrc||el.src;
  var bg=getComputedStyle(el).backgroundImage;
  if(bg&&bg!=='none'){var m=bg.match(/url\(["']?([^"')]+)["']?\)/);if(m)return m[1];}
 }
 return '';
}
function clear(){if(timer){clearTimeout(timer);timer=null;}}
document.addEventListener('touchstart',function(e){
 clear();if(e.touches.length!==1)return;
 sx=e.touches[0].clientX;sy=e.touches[0].clientY;
 timer=setTimeout(function(){var u=urlAt(sx,sy);if(u){try{window.MfbSaver.onImage(u);}catch(x){}}},650);
},{passive:true,capture:true});
document.addEventListener('touchmove',function(e){var t=e.touches[0];if(t&&(Math.abs(t.clientX-sx)>12||Math.abs(t.clientY-sy)>12))clear();},{passive:true,capture:true});
document.addEventListener('touchend',clear,{passive:true,capture:true});
document.addEventListener('touchcancel',clear,{passive:true,capture:true});
})();
"""
}
