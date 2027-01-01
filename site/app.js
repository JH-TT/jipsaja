import { maxAffordable, quote, rulesAsOf } from './engine.js';
import { setupLoans } from './loans.js';

const $ = id => document.getElementById(id);
const MAN = 10000;
const KEY = 'jipsaja.v1';
const AREAS = {
  REGULATED: ['규제지역', '서울 전역과 과천·광명·구리·의왕·하남시, 성남시, 수원 장안·팔달·영통구, 안양 동안구, 용인 기흥·수지구, 화성 동탄구'],
  CAPITAL: ['그 외 수도권', '규제지역이 아닌 경기도와 인천'],
  LOCAL: ['지방', '수도권 밖의 지역'],
};
const LIMITS = {
  LTV: q => `집값의 ${q.ltv}%까지만 빌릴 수 있는 규제(LTV)가 예산을 정했어요. 모은 돈이 늘면 예산도 늘어요.`,
  DSR: () => '소득 대비 상환액 규제(DSR)가 예산을 정했어요. 기존 대출을 줄이거나 소득이 늘면 더 빌릴 수 있어요.',
  PRICE_CAP: () => '집값별 대출 한도(6억, 4억, 2억원)가 예산을 정했어요. 소득이 늘어도 대출은 더 늘지 않아요.',
  MONTHLY: () => '직접 정한 월 상환액이 예산을 정했어요.',
};
// 2026년 11월 은행 신규취급 평균: 고정형 5.01%, 변동형 4.91%
const SAMPLE = { income: 6000, cash: 20000, existingPay: 0, monthlyLimit: 0, extraCost: 300,
  firstTime: true, rateType: 'HYBRID_5Y', rate: 5.01, term: 30 };
const RATE_TYPES = {
  HYBRID_5Y: '처음 5년은 금리가 그대로이고, 그 뒤에는 시장 금리를 따라 보통 6개월이나 1년마다 바뀌어요.',
  PERIODIC_5Y: '5년마다 그때의 시장 금리로 바뀌고, 다음 5년 동안 그대로예요.',
  VARIABLE: '보통 6개월이나 1년마다 시장 금리를 따라 바뀌어요. 금리가 오르면 매달 갚을 돈도 늘어요.',
  FIXED: '다 갚을 때까지 금리가 바뀌지 않아 매달 갚을 돈이 같아요.',
};
const MONEY = ['income', 'cash', 'existingPay', 'monthlyLimit', 'extraCost'];
const MAX_MAN = 10_000_000; // 1,000억원

let state = { profile: { ...SAMPLE }, own: false, area: 'REGULATED', region: '', size: '0-999' };
try {
  const saved = JSON.parse(localStorage.getItem(KEY));
  if (saved?.profile) state = { ...state, ...saved, profile: { ...SAMPLE, ...saved.profile } };
} catch { /* 저장소를 못 쓰면 예시 조건으로 시작한다 */ }
if (!AREAS[state.area]) state.area = 'REGULATED';

const save = () => { try { localStorage.setItem(KEY, JSON.stringify(state)); } catch { /* 저장 없이 계속 쓴다 */ } };
const digits = text => Math.min(Number(text.replace(/\D/g, '')), MAX_MAN);
const comma = n => n.toLocaleString('ko-KR');

/** 원 단위 금액을 "4억 8,000만원"으로. */
function won(value) {
  const man = Math.round(value / MAN), eok = Math.floor(man / MAN), rest = man % MAN;
  return [eok && `${comma(eok)}억`, (rest || !eok) && `${comma(rest)}만`].filter(Boolean).join(' ') + '원';
}

const input = () => {
  const p = state.profile;
  return { ...p, ...Object.fromEntries(MONEY.map(k => [k, p[k] * MAN])) };
};

function row(name, value) {
  return `<div><dt>${name}</dt><dd>${value}</dd></div>`;
}
const costs = q => `<details class="sum"><summary><span>세금과 부대비용</span><span>${won(q.tax + q.brokerage + q.extra)}</span></summary>
  <dl>${row('취득 관련 세금', won(q.tax))}${row('중개보수(상한)', won(q.brokerage))}${row('기타 비용', won(q.extra))}</dl></details>`;

function renderBudget() {
  $('sample').hidden = state.own;
  $('areas').innerHTML = Object.entries(AREAS).map(([id, [name]]) =>
    `<button type="button" data-area="${id}" aria-pressed="${id === state.area}">${name}</button>`).join('');
  const result = maxAffordable(input(), state.area);
  if (!result) {
    $('budget').innerHTML = '<p class="lead">지금 조건으로는</p><p class="big">살 수 있는 집이 없어요</p><p class="why">대출은 집값의 일부만 나와서 모은 돈이 필요해요. <a href="#profile">내 조건</a>에서 쓸 수 있는 돈을 확인해 보세요.</p>';
  } else {
    const q = JSON.parse(result), own = q.price - q.loan;
    $('budget').innerHTML = `<p class="lead">살 수 있는 집값</p><p class="big">${won(q.price)}</p>
      <div class="bar" aria-hidden="true"><i style="flex:${own}"></i>${q.loan ? `<i style="flex:${q.loan}"></i>` : ''}</div>
      <dl>${row('<span class="key">내 돈</span>', won(own))}${row('<span class="key loan">대출</span>', won(q.loan))}${row(`매달 갚을 돈(${q.term}년)`, won(q.monthly))}</dl>${costs(q)}
      <p class="why">${LIMITS[q.limit](q)}</p>
      <p class="why"><a href="#loans">정책대출까지 비교해 최대 대출 찾기</a></p>
      <details class="help"><summary>${AREAS[state.area][0]}에 해당하는 곳</summary><p>${AREAS[state.area][1]}</p></details>`;
  }
  renderCheck();
}

function renderCheck() {
  const man = digits($('price').value);
  $('price-hint').textContent = man ? won(man * MAN) : '';
  if (!man) return void ($('checked').innerHTML = '');
  const q = JSON.parse(quote(input(), state.area, man * MAN, 84.9));
  $('checked').innerHTML = `<p class="verdict${q.shortfall ? ' bad' : ''}">${q.shortfall ? `${won(q.shortfall)}이 모자라요` : '살 수 있어요'}</p>
    <dl>${row('최대 대출', won(q.loan))}${row('필요한 내 돈', won(q.requiredCash))}${row('매달 갚을 돈', won(q.monthly))}</dl>${costs(q)}`;
}

function fillProfile() {
  for (const k of MONEY) $(k).value = comma(state.profile[k]);
  for (const k of ['rateType', 'rate', 'term']) $(k).value = state.profile[k];
  $('firstTime').checked = state.profile.firstTime;
  describeRateType();
}

function describeRateType() {
  $('rateType-hint').textContent = RATE_TYPES[state.profile.rateType];
}

function formatMoney(el) {
  const n = digits(el.value);
  el.value = el.value.trim() ? comma(n) : '';
  return n;
}

$('profile').addEventListener('input', ({ target: el }) => {
  const p = state.profile;
  if (MONEY.includes(el.id)) p[el.id] = formatMoney(el);
  else if (el.id === 'firstTime') p.firstTime = el.checked;
  else if (el.id === 'term') p.term = Number(el.value);
  else if (el.id === 'rate') {
    const rate = Number(el.value.replace(',', '.'));
    const valid = el.value.trim() !== '' && rate >= 0 && rate <= 30;
    el.setAttribute('aria-invalid', !valid);
    if (!valid) return;
    p.rate = rate;
  } else {
    p.rateType = el.value;
    describeRateType();
  }
  state.own = true;
  save();
  renderBudget();
});
for (const id of ['profile', 'check']) $(id).addEventListener('submit', e => e.preventDefault());
$('price').addEventListener('input', e => { formatMoney(e.target); renderCheck(); });
function setArea(area) {
  state.area = area;
  save();
  renderBudget();
}
$('areas').addEventListener('click', e => {
  const area = e.target.dataset.area;
  if (!area) return;
  setArea(area);
  document.querySelector(`[data-area=${area}]`).focus();
});
$('reset').addEventListener('click', () => {
  state.profile = { ...SAMPLE };
  state.own = false;
  save();
  $('rate').removeAttribute('aria-invalid');
  fillProfile();
  renderBudget();
});

/* 아파트 목록 */
let index = null, homes = [], shown = 0, loading = 0;

async function loadIndex() {
  try {
    const res = await fetch('data/index.json');
    if (res.ok) index = await res.json();
  } catch { /* 자료가 아직 없거나 오프라인 */ }
  $('homes-ready').hidden = !index;
  $('homes-empty').hidden = !!index;
  if (!index) return;
  for (const province of new Set(index.regions.map(r => r.province))) {
    const group = document.createElement('optgroup');
    group.label = province;
    for (const r of index.regions.filter(r => r.province === province)) group.append(new Option(r.name, r.code));
    $('region').append(group);
  }
  if (!index.regions.some(r => r.code === state.region)) state.region = index.regions[0].code;
  $('region').value = state.region;
  $('size').value = state.size;
  loadHomes();
}

async function loadHomes() {
  const ticket = ++loading;
  $('homes-summary').textContent = '불러오는 중이에요.';
  $('homes').replaceChildren();
  $('more').hidden = true;
  let rows = null;
  try {
    const res = await fetch(`data/${state.region}.json`);
    if (res.ok) rows = await res.json();
  } catch { /* 아래에서 알린다 */ }
  if (ticket !== loading) return;
  if (!rows) return void ($('homes-summary').textContent = '자료를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 골라 주세요.');
  homes = rows;
  renderHomes();
}

let fitting = [];
function renderHomes() {
  if (!index || !homes) return;
  const region = index.regions.find(r => r.code === state.region);
  const [min, max] = state.size.split('-').map(Number), me = input();
  fitting = homes.filter(h => h.m > min && h.m <= max)
    .map(h => ({ ...h, q: JSON.parse(quote(me, region.area, h.p * MAN, h.m)) }))
    .filter(h => !h.q.shortfall);
  $('homes-summary').textContent = fitting.length
    ? `최근 ${index.months}개월 거래 중 ${comma(fitting.length)}곳. 값은 가장 최근 거래가, 월 상환액은 최대로 빌렸을 때예요. ${index.updated} 갱신`
    : `최근 ${index.months}개월 동안 예산 안에서 거래된 집이 없어요. 다른 지역이나 면적을 골라 보세요.`;
  $('homes').replaceChildren();
  shown = 0;
  showMore();
}

function showMore() {
  const cell = (tag, text) => Object.assign(document.createElement(tag), { textContent: text });
  for (const h of fitting.slice(shown, shown + 30)) {
    const li = document.createElement('li');
    li.append(cell('b', h.n), cell('b', won(h.p * MAN)),
      cell('span', `${h.d} · ${Math.round(h.m)}㎡ · ${h.f}층 · ${h.y}년 · ${h.t}`), cell('span', `월 ${won(h.q.monthly)}`));
    $('homes').append(li);
  }
  shown += 30;
  $('more').hidden = shown >= fitting.length;
}
$('more').addEventListener('click', showMore);
$('region').addEventListener('change', e => { state.region = e.target.value; save(); loadHomes(); });
$('size').addEventListener('change', e => { state.size = e.target.value; save(); renderHomes(); });

const renderLoans = setupLoans({ state, save, input, won, row, costs, comma, digits, formatMoney, AREAS, LIMITS, onArea: setArea });

/* 화면 전환 */
const VIEWS = ['budget', 'loans', 'homes', 'profile'];
function show() {
  const view = VIEWS.find(v => `#${v}` === location.hash) ?? 'budget';
  for (const v of VIEWS) $(`view-${v}`).hidden = v !== view;
  for (const a of document.querySelectorAll('nav a')) {
    if (a.hash === `#${view}`) a.setAttribute('aria-current', 'page');
    else a.removeAttribute('aria-current');
  }
  if (view === 'homes') renderHomes();
  if (view === 'loans') renderLoans();
  scrollTo(0, 0);
}
addEventListener('hashchange', show);

$('rules').textContent = rulesAsOf();
fillProfile();
renderBudget();
show();
loadIndex();
navigator.serviceWorker?.register('sw.js').catch(() => { /* 오프라인 저장만 안 된다 */ });
