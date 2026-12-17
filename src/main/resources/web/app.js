'use strict';
const $=id=>document.getElementById(id);
const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
let state, me, current, page='home', nextAction, requestId=0, timer, noticeTimer;
async function api(action,data={}) {
  const response=await fetch('/api/'+action,{method:'POST',headers:{'Content-Type':'application/json','X-RecipeShare':'1'},body:JSON.stringify(data)});
  const result=await response.json();
  if(!response.ok) throw new Error(result.error);
  return result;
}
function notice(message) {
  $('toast').textContent=message;
  $('toast').hidden=false;
  clearTimeout(noticeTimer);
  noticeTimer=setTimeout(()=>$('toast').hidden=true,3500);
}
function show(html) {
  $('error').textContent='';
  $('content').innerHTML=html;
  if(!$('modal').open) $('modal').showModal();
  $('modal').scrollTop=0;
  $('content').querySelector('input')?.focus({preventScroll:true});
}
function closeModal() { $('modal').close(); }
function failure(e) {
  if(!$('modal').open) return notice(e.message);
  $('error').textContent=e.message;
  $('error').scrollIntoView({block:'nearest'});
}
function photo(r) {
  const names=['Maqluba','Musakhan','Hummus','Fattoush','Knafeh','Shakshuka','Lentil Soup'];
  const n=names.indexOf(r.recipe_name);
  return `<div class="photo p${n<0?7:n}"></div>`;
}
function rating(r) {
  return r.rating_count?`<span class="rating"><b>★</b> ${r.avg_stars.toFixed(2)} <small>(${r.rating_count})</small></span>`:'<small>Not rated</small>';
}
function card(r) {
  return `<button class="card" data-act="detail" data-id="${r.recipe_id}">
   ${photo(r)}<div class="cardBody">
   <div class="line spread"><span class="tag">${esc(r.category_name)}</span>${rating(r)}</div>
   <h2>${esc(r.recipe_name)}</h2><div class="by">By ${esc(r.full_name)}</div>
   <div class="line meta"><svg width="16" height="16" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true"><circle cx="10" cy="10" r="8"/><path d="M10 5v5l3 2"/></svg>${r.cooking_time_minutes} min <i></i> ${r.difficulty_level}<strong>→</strong></div>
   </div></button>`;
}
async function browse() {
  if(page==='reports') return;
  const id=++requestId, params={};
  for(const field of ['category','difficulty','sort','search']) {
    const value=$(field).value.trim();
    if(value) params[field]=value;
  }
  if(page==='mine') params.mine=true;
  const data=await api('browse',params);
  if(id!==requestId) return;
  state=data;
  me=state.people[0];
  $('login').textContent=me?me.full_name.split(' ')[0]+' ▾':'Sign in';
  $('category').innerHTML='<option value="">All categories</option>'+state.categories.map(c=>`<option value="${c.category_id}">${esc(c.category_name)}</option>`).join('');
  $('category').value=params.category||'';
  $('clear').hidden=!(params.category||params.difficulty||params.search);
  $('heading').textContent=page==='mine'?'My recipes':'Explore recipes';
  $('count').textContent=state.recipes.length+(state.recipes.length===1?' recipe':' recipes');
  $('cards').innerHTML=state.recipes.map(card).join('')||`<div class="empty"><h2>${page==='mine'&&$('clear').hidden?'Your cookbook is empty':'No recipes found'}</h2><button class="primary" data-act="${$('clear').hidden?'create':'clear'}">${$('clear').hidden?'Add a recipe':'Clear filters'}</button></div>`;
}
function reset() {
  for(const id of ['category','difficulty','search']) $(id).value='';
  $('sort').value='latest';
}
async function navigate(target) {
  closeModal();
  page=target;
  requestId++;
  reset();
  document.querySelectorAll('nav button').forEach(b=>b.classList.toggle('active',b.dataset.act===target));
  $('catalog').hidden=page==='reports';
  $('reports').hidden=page!=='reports';
  if(page==='reports') await report();
  else await browse();
}
async function detail(id) {
  const r=await api('detail',{id});
  current=r;
  show(`${photo(r)}<div class="pad"><div class="line spread"><span class="tag">${esc(r.category_name)}</span>${rating(r)}</div>
    <h2 id="dialogTitle">${esc(r.recipe_name)}</h2>
    <p class="by">By ${esc(r.full_name)} &nbsp; · &nbsp; ${r.cooking_time_minutes} min &nbsp; · &nbsp; ${r.difficulty_level}</p>
    <h3>Ingredients</h3>${r.items.map(i=>`<div class="line spread item"><span>${esc(i.name)}</span><b>${i.quantity} ${esc(i.unit)}</b></div>`).join('')}
    <h3>Preparation</h3><p class="steps" dir="auto">${esc(r.preparation_steps)}</p>
    <div class="actions">${me?`<div class="line"><b>Your rating</b> <div class="stars">${[1,2,3,4,5].map(n=>`<button data-act="rate" data-id="${n}" aria-label="${n} stars" class="${r.my_stars>=n?'gold':''}">★</button>`).join('')}</div>${r.my_stars?'<button data-act="unrate">Remove</button>':''}</div>`:'<button class="secondary" data-act="signRate">Sign in to rate</button>'}
    ${me?.user_id===r.user_id?'<div class="line"><button class="primary" data-act="edit">Edit recipe</button><button class="danger" data-act="delete">Delete recipe</button></div>':''}</div></div>`);
}
function auth(register=false) {
  show(`<form class="pad" id="auth" data-mode="${register?'register':'login'}">
    <div class="kicker">SUMAC</div><h2 id="dialogTitle">${register?'Create an account':'Sign in'}</h2>
    ${register?'<label>Full name<input name="name" maxlength="100" required autocomplete="name"></label>':''}
    <label>Email<input type="email" name="email" required maxlength="150" autocomplete="email"></label>
    <label>Password<input type="password" name="password" minlength="8" maxlength="128" required autocomplete="${register?'new-password':'current-password'}" placeholder="At least 8 characters"></label>
    <button class="primary">${register?'Create account':'Sign in'}</button>
    <button type="button" data-act="${register?'login':'register'}">${register?'Already a member? Sign in':'Create an account'}</button>
    ${register?'':'<button type="button" class="secondary" data-act="demo">Use demo account</button>'}</form>`);
}
function row(i={}) {
  return `<div class="ingredient"><input aria-label="Ingredient" list="names" maxlength="80" placeholder="Ingredient" required value="${esc(i.name)}"><input aria-label="Quantity" type="number" required step="0.01" min="0.01" max="999999.99" placeholder="Qty" value="${esc(i.quantity)}"><input aria-label="Unit" maxlength="20" required placeholder="Unit" value="${esc(i.unit)}"><button type="button" data-act="minus" aria-label="Remove ingredient">×</button></div>`;
}
function editor(r={}) {
  show(`<form class="pad" id="editor">
  <div class="kicker">MY COOKBOOK</div><h2 id="dialogTitle">${r.recipe_id?'Edit recipe':'Add recipe'}</h2>
  ${r.recipe_id?`<input type="hidden" name="id" value="${r.recipe_id}">`:''}
  <label>Recipe name<input name="name" required maxlength="120" value="${esc(r.recipe_name)}"></label>
  <label>Category<input name="category" list="cats" required maxlength="50" value="${esc(r.category_name)}" placeholder="Choose or type a new category"></label>
  <datalist id="cats">${state.categories.map(c=>`<option value="${esc(c.category_name)}">`).join('')}</datalist>
  <div class="two"><label>Time (minutes)<input type="number" name="minutes" min="1" max="2147483647" required value="${esc(r.cooking_time_minutes)}"></label>
  <label>Difficulty<select name="difficulty">${['Easy','Medium','Hard'].map(d=>`<option ${r.difficulty_level===d?'selected':''}>${d}</option>`).join('')}</select></label></div>
  <div><b>Ingredients</b><div id="rows">${(r.items||[{}]).map(row).join('')}</div>
  <datalist id="names">${state.ingredients.map(i=>`<option value="${esc(i.ingredient_name)}">`).join('')}</datalist>
  <button type="button" data-act="plus">＋ Add ingredient</button></div>
  <label>Preparation steps<textarea name="steps" maxlength="12000" required rows="4" dir="auto">${esc(r.preparation_steps)}</textarea></label>
  <button class="primary">${r.recipe_id?'Save changes':'Publish recipe'}</button></form>`);
}
async function report() {
  const data=await api('reports');
  const bars=(rows,minutes)=>rows.map(r=>`<div class="barRow"><div class="line spread"><span>${esc(r.category_name||r.ingredient_name)}</span><b>${minutes&&r.minutes!=null?r.minutes+' min avg. &nbsp; · &nbsp; ':''}${r.total}</b></div><div class="track"><div style="width:${100*r.total/Math.max(1,rows[0].total)}%"></div></div></div>`).join('')||'<p>No shared ingredients yet.</p>';
  $('reports').innerHTML=`<div class="headline"><div><div class="kicker">COOKBOOK REPORTS</div><h1>Kitchen statistics</h1></div><button class="secondary" data-act="print">Print / Save PDF</button></div>
    <div class="two charts"><article><h2>Recipes by category</h2><p>Mean cooking time and recipe count</p>${bars(data.categories,true)}</article>
    <article><h2>Shared ingredients</h2><p>Ingredients used in at least two recipes, by recipe count</p>${bars(data.ingredients,false)}</article></div>
    <article><h2>Recipe ranking</h2><p>Sorted by average stars, then number of ratings.</p><table><thead><tr><th>Recipe</th><th>Category</th><th>Average</th><th>Ratings</th></tr></thead><tbody>
    ${data.ranking.map(r=>`<tr><td><button data-act="detail" data-id="${r.recipe_id}">${esc(r.recipe_name)}</button></td><td>${esc(r.category_name)}</td><td>${r.avg_stars?.toFixed(2)??'Not rated'}</td><td>${r.rating_count}</td></tr>`).join('')}</tbody></table></article>`;
}
async function refresh() { return page==='reports'?report():browse(); }
async function act(action,id,button) {
  if(['mine','create','signRate'].includes(action)&&!me) {
    nextAction=action;
    return auth();
  }
  switch(action) {
    case 'close': return closeModal();
    case 'home': case 'mine': case 'reports': return navigate(action);
    case 'clear': reset(); return browse();
    case 'print': return window.print();
    case 'create': return editor();
    case 'edit': return editor(current);
    case 'detail': return detail(id);
    case 'account':
      nextAction=null;
      if(!me) return auth();
      return show(`<div class="pad"><h2 id="dialogTitle">${esc(me.full_name)}</h2><button data-act="mine">My recipes</button> <button class="secondary" data-act="logout">Sign out</button></div>`);
    case 'login': case 'register': return auth(action==='register');
    case 'demo':
      $('auth').elements.email.value='ahmad.khalil@example.test';
      $('auth').elements.password.value='SumacDemo26!';
      return $('auth').requestSubmit();
    case 'logout': await api('logout'); return navigate('home');
    case 'plus': $('rows').insertAdjacentHTML('beforeend',row()); return $('rows').lastElementChild.firstElementChild.focus();
    case 'minus':
      if($('rows').children.length===1) throw new Error('A recipe needs at least one ingredient.');
      return button.parentElement.remove();
    case 'delete':
      if(!confirm('Delete this recipe, its ingredient links and all its ratings?')) return;
      await api('delete',{id:current.recipe_id}); closeModal(); await refresh(); return notice('Recipe deleted.');
    case 'rate': case 'unrate': {
      const recipeId=current.recipe_id;
      await api(action,{id:recipeId,stars:id});
      await refresh();
      await detail(recipeId);
      $('modal').scrollTop=$('modal').scrollHeight;
      break;
    }
  }
}
async function submit(form) {
  const values=Object.fromEntries(new FormData(form));
  if(form.id==='auth') {
    await api(form.dataset.mode,values);
    closeModal();
    const after=nextAction;
    nextAction=null;
    if(page==='reports') { const d=await api('browse'); me=d.people[0]; state=d; $('login').textContent=me.full_name.split(' ')[0]+' ▾'; }
    else await browse();
    if(after==='signRate') return detail(current.recipe_id);
    if(after) return act(after);
    return notice('Signed in.');
  }
  values.items=[...$('rows').children].map(el=>{
    const [name,qty,unit]=el.querySelectorAll('input');
    return {name:name.value,quantity:qty.valueAsNumber,unit:unit.value};
  });
  const result=await api('save',values);
  await navigate('mine');
  await detail(result.id);
}
document.addEventListener('click',e=>{
  const button=e.target.closest('[data-act]');
  if(button) act(button.dataset.act,Number(button.dataset.id),button).catch(failure);
});
document.addEventListener('submit',async e=>{
  e.preventDefault();
  const form=e.target;
  if(form.dataset.busy) return;
  form.dataset.busy='yes';
  try { await submit(form); } catch(error) { failure(error); } finally { delete form.dataset.busy; }
});
$('search').oninput=()=>{clearTimeout(timer);timer=setTimeout(()=>browse().catch(failure),180);};
for(const field of ['category','difficulty','sort']) $(field).onchange=()=>browse().catch(failure);
browse().catch(failure);
