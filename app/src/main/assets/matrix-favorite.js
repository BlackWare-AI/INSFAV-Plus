'use strict';
/* Loaded after app.js: reliable touch long-press, visible heart feedback and directional placeholder polish. */
(()=>{
 let active=null;
 const clear=()=>{if(!active)return;clearTimeout(active.button._favoriteHold);active.button._favoriteHold=0;active=null;};
 document.addEventListener('pointermove',event=>{if(active&&active.pointerId===event.pointerId&&Math.hypot(event.clientX-active.x,event.clientY-active.y)>18)clear();},true);
 document.addEventListener('pointerup',event=>{if(active&&active.pointerId===event.pointerId)clear();},true);
 document.addEventListener('pointercancel',event=>{if(active&&active.pointerId===event.pointerId)clear();},true);
 bindMatrixFavorite=(button,user)=>{
  button._favoriteTriggered=false;
  button.onpointerdown=event=>{
   if(event.button!==undefined&&event.button!==0||event.isPrimary===false)return;
   clear();button._favoriteTriggered=false;active={button,pointerId:event.pointerId,x:event.clientX,y:event.clientY};
   button._favoriteHold=setTimeout(()=>{
    if(!active||active.button!==button||!button.isConnected){clear();return;}
    active=null;button._favoriteHold=0;button._favoriteTriggered=true;
    button.classList.remove('favorite-confirm');void button.offsetWidth;button.classList.add('favorite-confirm');
    request('favorite-add-matrix',{user});setTimeout(()=>button.classList.remove('favorite-confirm'),850);
   },3000);
  };
  button.oncontextmenu=event=>event.preventDefault();button.classList.toggle('is-favorite',favoriteUsers.has(user));
 };
 for(const button of document.querySelectorAll('.matrix-row .avatar'))bindMatrixFavorite(button,button.dataset.user);
 const attach=attachAvatar,showPlaceholder=placeholder,prioritize=prioritizeAvatars;
 attachAvatar=(button,entry)=>{button.classList.remove('is-scroll-pending');return attach(button,entry);};
 placeholder=button=>{button.classList.remove('is-scroll-pending');return showPlaceholder(button);};
 let idleTimer=0;
 prioritizeAvatars=(top=-$('list').getBoundingClientRect().top)=>{
  prioritize(top);const fast=Math.abs(scrollVelocity)>=1.1;
  for(const node of mounted.values())for(const button of node.querySelectorAll('.avatar')){
   const index=button._rowIndex,row=rows[index],entry=button._imageEntry;
   if(!fast||!entry||!row||entry.status==='ready'||entry.status==='failed'){button.classList.remove('is-scroll-pending');continue;}
   const y=positions[index]-top,bottom=y+row.height;
   const entering=scrollVelocity>0?y>=innerHeight*.55&&y<=innerHeight*1.15:bottom<=innerHeight*.45&&bottom>=-innerHeight*.15;
   button.classList.toggle('is-scroll-pending',entering);
  }
  clearTimeout(idleTimer);if(fast)idleTimer=setTimeout(()=>{idleTimer=0;schedule();},180);
 };
})();
