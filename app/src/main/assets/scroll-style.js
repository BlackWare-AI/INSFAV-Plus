(function(root){
'use strict';
const label=document.getElementById('scroll-style-label');
const value=document.getElementById('scroll-style-value');
const button=document.getElementById('scroll-style-choice');
const native=!!root.Android;
const i18n=root.InsfavI18n;
let style=0;
function updateLabel(){
  label.textContent=i18n&&i18n.locale().indexOf('tr')===0?'Kaydırma çubuğu':'Scroll bar style';
  value.textContent=style===1?'INSFAV':'Plus';
}
function apply(next){
  style=Number(next)===1?1:0;
  document.documentElement.classList.toggle('insfav-scroll-style',style===1);
  updateLabel();
}
function save(next){
  const selected=Number(next)===1?1:0;
  apply(selected);
  if(native){
    root.Android.request(JSON.stringify({command:'scroll-style',style:selected}));
  }else{
    try{root.localStorage.setItem('insfav-plus-scroll-style',String(selected));}catch(_){}
  }
}
const previousEvent=root.nativeEvent;
if(typeof previousEvent==='function'){
  root.nativeEvent=function(event,data){
    previousEvent(event,data);
    if(event==='bootstrap'&&data&&data.scrollStyle!==undefined)apply(data.scrollStyle);
    else if(event==='scroll-style'&&data)apply(data.style);
  };
}
if(i18n){
  const previousChange=i18n.onChange;
  i18n.onChange=function(){if(typeof previousChange==='function')previousChange();updateLabel();};
}
button.addEventListener('click',function(){
  const title=i18n&&i18n.locale().indexOf('tr')===0?'Kaydırma çubuğu':'Scroll bar style';
  root.showChoice(button,title,[['Plus',0],['INSFAV',1]],style,save);
});
if(!native){
  try{const stored=root.localStorage.getItem('insfav-plus-scroll-style');if(stored!==null)style=Number(stored)===1?1:0;}catch(_){}
}
apply(style);
})(window);
