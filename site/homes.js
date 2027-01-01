// '아파트' 화면: 자료 불러오기, 지도와 목록, 단지 상세, 환경 점수
import { reviewBox } from './ai.js';
import { spotCard } from './pins.js';
import { rebuildBox } from './rebuild.js';

const $ = id => document.getElementById(id);
const MAN = 10000;
/** 가까운 시설별 배점. 걸어서 near분 이내면 만점, far분 이상이면 0점. 순서는 Surroundings.KINDS와 같다. */
export const ENV = [
  { name: '지하철역', weight: 40, near: 5, far: 25 },
  { name: '초등학교', weight: 25, near: 5, far: 20 },
  { name: '마트', weight: 10, near: 5, far: 20 },
  { name: '공원', weight: 15, near: 5, far: 20 },
  { name: '병원', weight: 10, near: 10, far: 40 },
];
const WALK = 1.3 / 67; // 길은 직선보다 약 1.3배 멀고, 1분에 67m(시속 4km)를 걷는다고 본다
const ZOOM = { dong: 11, home: 13.5 };
const SIZES = ['0-999', '0-60', '60-85', '85-999']; // index.json의 mid 순서

export const esc = text => String(text).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
export const minutes = meters => Math.max(1, Math.round(meters * WALK));
export const points = (e, i) => {
  const { weight, near, far } = ENV[i];
  return e ? weight * Math.min(1, Math.max(0, (far - minutes(e[0])) / (far - near))) : 0;
};
const scoreOf = env => env && Math.round(env.reduce((sum, e, i) => sum + points(e, i), 0));
export const median = list => list.length ? [...list].sort((a, b) => a - b)[Math.floor(list.length / 2)] : 0;
export const eok = man => man >= 9950 ? `${(man / MAN).toFixed(1).replace(/\.0$/, '')}억` : `${(Math.round(man / 100) * 100).toLocaleString('ko-KR')}만`;
const day = iso => `${iso.slice(2, 4)}.${iso.slice(5, 7)}.${iso.slice(8)}`;

export function initHomes({ state, save, input, quote, maxAffordable, won, comma }) {
  state.mode ??= 'map';
  state.sort ??= 'price';
  // 예산에서 아래위로 얼마까지 볼지(만원). 'all'은 제한 없음. 예전의 '예산 넘는 집도 보기'는 위쪽 제한 없음으로 잇는다
  state.below ??= 'all';
  state.above ??= state.over ? 'all' : '0';
  delete state.over;
  if (!SIZES.includes(state.size)) state.size = SIZES[0];

  let projects = {}; // 시군구코드 → [동, 단지, 재건축 단계, 구역 이름] 목록
  let index = null, map = null, opening = false, shown = 0, listed = [], me = null, turn = 0;
  let chosen = null; // 목록에서 골라 지도로 옮겨 간 { apt, home }
  let place = null; // 그때 목록을 보던 자리
  const budgets = new Map(); // 지역 구분 → 지금 조건의 예산(만원)
  const regions = new Map(); // 시군구코드 → 단지 목록(불러오는 중이면 Promise)

  const regionOf = code => index.regions.find(r => r.code === code);
  const inSize = home => { const [min, max] = state.size.split('-').map(Number); return home.m > min && home.m <= max; };

  /** 내 조건으로 계산한 대출과 부족액. 조건이 바뀌면 다시 계산한다. */
  function money(home) {
    if (home.me !== me) {
      home.q = JSON.parse(quote(me, home.area, home.p * MAN, home.m));
      home.me = me;
    }
    return home.q;
  }
  const fits = home => !money(home).shortfall;

  /** 그 지역에서 살 수 있는 가장 비싼 집값(만원). 없으면 0. */
  function budget(area) {
    if (!budgets.has(area)) {
      const best = maxAffordable(me, area);
      budgets.set(area, best ? JSON.parse(best).price / MAN : 0);
    }
    return budgets.get(area);
  }
  /** 고른 폭으로 정해지는 집값의 [아래, 위]. */
  function range(area) {
    const base = budget(area);
    return [state.below === 'all' ? 0 : Math.max(0, base - state.below), state.above === 'all' ? Infinity : base + Number(state.above)];
  }
  /** 세금이 면적마다 달라 예산을 조금 넘어도 살 수 있는 집이 있다. 그런 집은 예산 안으로 본다. */
  function inRange(home) {
    const [min, max] = range(home.area);
    return home.p >= min && (fits(home) || state.above !== '0' && home.p <= max);
  }
  function showRange(region) {
    const base = budget(region.area), [min, max] = range(region.area);
    const sum = value => won(value).replaceAll(' ', '\u00a0'); // 금액 중간에서 줄이 바뀌지 않게 한다
    const from = min ? `${sum(min * MAN)}부터` : '', to = max === Infinity ? '' : `${sum(max * MAN)}까지`;
    $('range').textContent = (base ? `${region.name} 예산은 ${sum(base * MAN)}이에요. ` : `${region.name}에는 지금 조건으로 살 수 있는 집이 없어요. `)
      + (!from && state.above === '0' ? '' : from || to ? `${[from, to].filter(Boolean).join(' ')} 보여요.` : '값에 상관없이 모두 보여요.');
  }

  /** 같은 단지의 여러 면적을 하나로 묶는다. */
  function group(rows, region) {
    const all = new Map();
    for (const row of rows) {
      const id = [region.code, row.d, row.n, row.y].join('|');
      if (!all.has(id)) all.set(id, { id, region, name: row.n, dong: row.d, year: row.y, at: row.a, env: row.e, score: scoreOf(row.e), homes: [],
        project: projects[region.code]?.find(([dong, name]) => dong === row.d && name === row.n && row.y <= 2002) });
      all.get(id).homes.push({ ...row, area: region.area });
    }
    for (const apt of all.values()) apt.homes.sort((a, b) => a.m - b.m);
    return [...all.values()];
  }

  function load(code) {
    if (!regions.has(code)) {
      regions.set(code, fetch(`data/${code}.json`).then(res => {
        if (!res.ok) throw new Error(res.status);
        return res.json();
      }).then(rows => {
        const apts = group(rows, regionOf(code));
        regions.set(code, apts);
        return apts;
      }).catch(() => { regions.delete(code); return null; }));
    }
    return regions.get(code);
  }

  /** 단지를 대표하는 집: 예산 안에서 가장 비싼 것, 없으면 가장 싼 것. 고른 범위에 집이 없으면 undefined. */
  function pick(apt) {
    const homes = apt.homes.filter(h => inSize(h) && inRange(h)), ok = homes.filter(fits);
    if (ok.length) return ok.reduce((a, b) => b.p > a.p ? b : a);
    return homes.length ? homes.reduce((a, b) => b.p < a.p ? b : a) : undefined;
  }

  /* 지도 */
  async function openMap() {
    if (map || opening) return map?.resize();
    const at = regionOf(state.region).at ?? [37.55, 126.99];
    opening = true;
    try {
      const { createMap } = await import('./map.js');
      map = await createMap($('map'), { center: [at[1], at[0]], zoom: 12.5, onMove: renderMap });
      if (chosen) map.fly(chosen.apt.at, 16); // 지도를 여는 사이에 목록에서 골랐을 수 있다
      renderMap();
    } catch {
      $('map-note').textContent = '지도를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 열어 주세요. 목록은 그대로 볼 수 있어요.';
    } finally {
      opening = false;
    }
  }

  async function renderMap() {
    if (!map || state.mode !== 'map' || $('view-homes').hidden) return;
    const ticket = ++turn, zoom = map.zoom(), view = map.bounds();
    const visible = at => at && view.contains([at[1], at[0]]);
    if (zoom < ZOOM.dong) {
      showRange(regionOf(state.region));
      const mid = SIZES.indexOf(state.size);
      map.draw(index.regions.filter(r => visible(r.at)).map(r => ({
        id: r.code, at: r.at, top: eok(r.mid[mid]), bottom: r.name, on: false,
        label: `${r.name}, 거래가 중간값 ${eok(r.mid[mid])}`, pick: () => map.fly(r.at, 12.5),
      })));
      $('map-note').textContent = '시군구별 거래가 중간값이에요. 누르면 동네로 들어가요.';
      return;
    }
    // 화면에 걸친 시군구를 가운데에서 가까운 순서로 불러온다
    const c = map.center();
    const near = index.regions.filter(r => r.box && r.box[0] < view.getNorth() && r.box[2] > view.getSouth()
      && r.box[1] < view.getEast() && r.box[3] > view.getWest())
      .sort((a, b) => Math.hypot(a.at[0] - c.lat, a.at[1] - c.lng) - Math.hypot(b.at[0] - c.lat, b.at[1] - c.lng)).slice(0, 8);
    showRange(near[0] ?? regionOf(state.region));
    if (near.some(r => !Array.isArray(regions.get(r.code)))) $('map-note').textContent = '불러오는 중이에요.';
    const loaded = await Promise.all(near.map(r => load(r.code)));
    if (ticket !== turn) return;
    const apts = loaded.flatMap(list => list ?? []).filter(a => visible(a.at))
      .map(apt => ({ apt, home: pick(apt) })).filter(x => x.home);
    // 위치를 모르는 단지도 같은 동의 단지가 보이면 그 동의 수에 넣는다
    const dongOf = apt => `${apt.region.code}|${apt.dong}`, inView = new Set(apts.map(x => dongOf(x.apt)));
    const lost = loaded.flatMap(list => list ?? []).filter(a => !a.at && inView.has(dongOf(a)))
      .map(apt => ({ apt, home: pick(apt) })).filter(x => x.home);
    const affordable = apts.filter(x => fits(x.home)).length;
    if (zoom < ZOOM.home) {
      const dongs = Map.groupBy([...apts, ...lost], x => dongOf(x.apt));
      map.draw([...dongs].map(([id, list]) => {
        const placed = list.filter(x => x.apt.at);
        const at = [0, 1].map(k => placed.reduce((sum, x) => sum + x.apt.at[k], 0) / placed.length);
        const ok = list.filter(x => fits(x.home)), price = eok(median(list.map(x => x.home.p)));
        const dong = list[0].apt.dong.split(' ').at(-1);
        return { id, at, top: dong, bottom: `${list.length}곳 · ${price}`, on: ok.length > 0,
          label: `${dong}, 단지 ${list.length}곳, 그중 예산 안 ${ok.length}곳, 중간값 ${price}`, pick: () => map.fly(at, 14.5) };
      }).sort((a, b) => b.on - a.on));
    } else {
      const isChosen = x => x.apt === chosen?.apt;
      map.draw(apts.sort((a, b) => isChosen(b) - isChosen(a) || fits(b.home) - fits(a.home) || b.apt.score - a.apt.score).slice(0, 150).map(({ apt, home }) => ({
        chosen: apt === chosen?.apt, id: apt.id, at: apt.at, top: eok(home.p), bottom: `${Math.floor(home.m)}㎡ · ${apt.score}점`, on: fits(home),
        label: `${apt.name}, ${won(home.p * MAN)}, 환경 점수 ${apt.score}점`, pick: () => open(apt, home),
      })));
    }
    const hidden = lost.length, close = zoom >= ZOOM.home;
    $('map-note').textContent = loaded.includes(null) ? '일부 지역을 불러오지 못했어요. 지도를 움직이면 다시 불러와요.'
      : !apts.length ? '이 화면에는 고른 범위에서 거래된 집이 없어요. 지도를 옮기거나 예산 폭을 넓혀 보세요.'
      : close ? `단지 ${comma(apts.length)}곳 가운데 ${comma(affordable)}곳이 예산 안이에요.${hidden ? ` 위치를 못 찾은 ${comma(hidden)}곳은 목록에만 있어요.` : ''}`
      : '숫자는 고른 범위의 단지 수와 거래가 중간값이에요. 동네를 누르면 단지가 보여요.';
  }

  /* 목록 */
  async function renderList() {
    const code = state.region;
    showRange(regionOf(code));
    $('homes').replaceChildren();
    $('more').hidden = true;
    $('homes-summary').textContent = '불러오는 중이에요.';
    const apts = await load(code);
    if (code !== state.region || state.mode !== 'list') return;
    if (!apts) return void ($('homes-summary').textContent = '자료를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 골라 주세요.');
    listed = apts.map(apt => ({ apt, home: pick(apt) })).filter(x => x.home)
      .sort((a, b) => state.sort === 'score' && (b.apt.score ?? -1) - (a.apt.score ?? -1) || b.home.p - a.home.p);
    $('homes-summary').textContent = listed.length
      ? `최근 ${index.months}개월 안에 거래된 단지 ${comma(listed.length)}곳. 값은 가장 최근 거래가예요.`
      : `최근 ${index.months}개월 동안 고른 범위에서 거래된 집이 없어요. 예산 폭을 넓히거나 다른 지역을 골라 보세요.`;
    $('homes').replaceChildren();
    shown = 0;
    showMore();
    if (place) {
      while (shown < place.shown && shown < listed.length) showMore();
      scrollTo(0, place.y);
      place = null;
    }
  }

  /** 목록에서 고른 단지를 지도에서 보여 준다. 위치를 모르면 바로 단지 화면을 연다. */
  function toMap(apt, home) {
    if (!apt.at) return open(apt, home);
    place = { shown, y: scrollY };
    chosen = { apt, home };
    const made = map;
    setMode('map');
    made?.fly(apt.at, 16);
    spotCard($('spot'), chosen, { back: '목록으로', onBack: () => setMode('list'), onOpen: () => open(apt, home) });
  }

  function setMode(mode) {
    state.mode = mode;
    if (mode === 'list') leave();
    save();
    render();
  }
  function leave() {
    chosen = null;
    $('spot').hidden = true;
  }

  function showMore() {
    for (const { apt, home } of listed.slice(shown, shown + 30)) {
      const li = document.createElement('li'), button = document.createElement('button');
      button.type = 'button';
      button.innerHTML = `<b>${esc(apt.name)}</b><b>${eok(home.p)}</b><span>${esc(apt.dong)} · ${Math.floor(home.m)}㎡ · ${apt.year}년</span>
        <span${fits(home) ? '' : ' class="bad"'}>${fits(home) ? (apt.env ? `환경 ${apt.score}점` : '위치 모름') : '예산 초과'}</span>`;
      button.addEventListener('click', () => toMap(apt, home));
      li.append(button);
      $('homes').append(li);
    }
    shown += 30;
    $('more').hidden = shown >= listed.length;
  }

  /* 단지 상세 */
  const row = (name, value) => `<div><dt>${name}</dt><dd>${value}</dd></div>`;

  /** 같은 동(모자라면 같은 시군구)의 다른 단지 중 면적이 비슷한 집과 비교한다. */
  function compare(apt, home) {
    const others = regions.get(apt.region.code).filter(a => a !== apt);
    for (const [where, list] of [[apt.dong, others.filter(a => a.dong === apt.dong)], [apt.region.name, others]]) {
      const prices = list.flatMap(a => a.homes).filter(h => Math.abs(h.m - home.m) <= 7).map(h => h.p);
      if (prices.length < 3) continue;
      const mid = median(prices), gap = home.p - mid;
      return `${esc(where)}의 비슷한 면적 ${comma(prices.length)}곳은 중간값이 ${eok(mid)}이에요. 이 집은 `
        + (Math.abs(gap) < mid * 0.03 ? '그와 비슷해요.' : `그보다 ${eok(Math.abs(gap))} ${gap > 0 ? '비싸요' : '싸요'}.`);
    }
    return '';
  }

  function tips(apt, home) {
    const age = Number(index.updated.slice(0, 4)) - apt.year, list = [];
    if (home.c === 1) list.push(`최근 ${index.months}개월 동안 이 면적은 한 번만 거래됐어요. 한 건만으로는 시세를 알기 어려우니 지금 나온 매물 값도 함께 보세요.`);
    list.push(`전용 ${Math.floor(home.m)}㎡는 현관문 안쪽 넓이예요. 계단 같은 공용 공간을 더해 대략 ${Math.round(home.m / 0.75 / 3.3058)}평형으로 불러요.`);
    if (apt.year && age >= 30) list.push('지은 지 30년이 넘어 재건축 이야기가 나올 수 있는 나이예요. 기대가 값에 섞여 있을 수 있고, 실제로 진행 중인지는 구청에 확인해야 해요. 주차와 배관 상태도 직접 보세요.');
    else if (apt.year && age >= 15) list.push(`지은 지 ${age}년 됐어요. 배관, 새시, 엘리베이터를 언제 고쳤는지 물어보고 수리비를 예산에 넣으세요.`);
    return list;
  }

  function open(apt, home) {
    const q = money(home);
    const sizes = apt.homes.map((h, i) => `<button type="button" data-size="${i}" aria-pressed="${h === home}">${Math.floor(h.m)}㎡</button>`).join('');
    const scored = regions.get(apt.region.code).filter(a => a.env);
    const average = Math.round(scored.reduce((sum, a) => sum + a.score, 0) / scored.length);
    const env = apt.env ? `<p class="score"><b>${apt.score}</b>점 <span>${esc(apt.region.name)} 평균 ${average}점</span></p>
      <dl>${apt.env.map((e, i) => row(`${ENV[i].name}${e ? `<small>${esc(e[1])}${i === 0 && !e[1].endsWith('역') ? '역' : ''}</small>` : ''}`,
        `${e ? `걸어서 ${minutes(e[0])}분` : '3km 안에 없음'}<small>${Math.round(points(e, i))}/${ENV[i].weight}점</small>`)).join('')}</dl>
      <details class="help"><summary>점수를 매기는 방법</summary><p>가까울수록 높은 점수예요. ${ENV.map(k => `${k.name} ${k.near}분 안이면 ${k.weight}점, ${k.far}분이 넘으면 0점`).join(', ')}입니다.</p>
      <p>걷는 시간은 직선거리로 어림한 값이라 언덕, 큰길, 단지 입구 위치에 따라 달라요. 소음, 학군, 치안은 점수에 없어요. 동네 의원은 자료가 부족해 빼고 병원만 봅니다. 시설 위치는 OpenStreetMap 자료라 빠진 곳이 있을 수 있어요.</p></details>`
      : '<p class="hint">이 단지의 위치를 찾지 못해 점수를 매기지 못했어요.</p>';
    const note = compare(apt, home), place = encodeURIComponent(`${apt.region.name} ${apt.dong} ${apt.name}`);
    $('detail-body').innerHTML = `<h2 class="title" tabindex="-1">${esc(apt.name)}</h2>
      <p class="hint">${esc(apt.region.name)} ${esc(apt.dong)}${apt.year ? ` · ${apt.year}년 준공` : ''}</p>
      <div class="areas sizes" role="group" aria-label="전용면적">${sizes}</div>
      <p class="lead">가장 최근 거래가</p><p class="big">${won(home.p * MAN)}</p>
      <p class="verdict${q.shortfall ? ' bad' : ''}">${q.shortfall ? `내 돈이 ${won(q.shortfall)} 모자라요` : '예산 안이에요'}</p>
      <dl>${row('최대 대출', won(q.loan))}${row('필요한 내 돈', won(q.requiredCash))}${row('매달 갚을 돈', won(q.monthly))}</dl>
      ${note ? `<h3>동네와 비교</h3><p class="why">${note}</p>` : ''}
      <h3>환경 점수</h3>${env}
      <h3>최근 ${index.months}개월 거래</h3><dl>${home.h.map(([date, price, floor]) => row(`${day(date)} · ${floor}층`, won(price * MAN))).join('')}</dl>
      ${home.c > home.h.length ? `<p class="hint">최근 ${home.h.length}건만 보여요. 모두 ${home.c}건입니다.</p>` : ''}
      <div id="rebuild"></div>
      <div id="review"></div>
      <h3>이 집을 볼 때</h3><ul class="tips">${tips(apt, home).map(t => `<li>${t}</li>`).join('')}</ul>
      <h3>계약 전에 직접 확인하기</h3>
      <ul class="tips"><li><a href="https://map.naver.com/p/search/${place}" target="_blank" rel="noopener">네이버 지도</a>에서 정확한 위치와 지금 나온 매물</li>
      <li><a href="https://www.k-apt.go.kr" target="_blank" rel="noopener">K-apt</a>에서 관리비와 세대수</li>
      <li><a href="https://schoolzone.emac.kr" target="_blank" rel="noopener">학구도안내서비스</a>에서 배정되는 초등학교. 가장 가까운 학교가 아닐 수 있어요.</li>
      <li><a href="https://www.iros.go.kr" target="_blank" rel="noopener">인터넷등기소</a>에서 집주인과 빚(근저당). 계약하는 날과 잔금 치르는 날 다시 떼어 보세요.</li></ul>`;
    rebuildBox($('rebuild'), apt, home, regions.get(apt.region.code));
    reviewBox($('review'), apt, home);
    for (const b of $('detail-body').querySelectorAll('[data-size]')) {
      b.addEventListener('click', () => {
        open(apt, apt.homes[b.dataset.size]);
        $('detail-body').querySelector(`[data-size="${b.dataset.size}"]`).focus();
      });
    }
    if (!$('detail').open) {
      $('detail').showModal();
      $('detail').scrollTop = 0;
      $('detail-body').querySelector('h2').focus();
    }
  }
  $('detail-close').addEventListener('click', () => $('detail').close());
  $('detail').addEventListener('click', e => { if (e.target === $('detail')) $('detail').close(); });

  /* 조작 */
  function render() {
    if (!index || $('view-homes').hidden) return;
    me = input();
    budgets.clear();
    $('home-map').hidden = state.mode !== 'map';
    $('home-list').hidden = state.mode !== 'list';
    for (const b of $('modes').children) b.setAttribute('aria-pressed', b.dataset.mode === state.mode);
    if (state.mode === 'list') return void renderList();
    openMap();
    renderMap();
  }
  $('modes').addEventListener('click', e => {
    if (!e.target.dataset.mode) return;
    if (e.target.dataset.mode !== state.mode) setMode(e.target.dataset.mode);
  });
  $('region').addEventListener('change', e => {
    state.region = e.target.value;
    leave();
    place = null;
    save();
    const at = regionOf(state.region).at;
    if (state.mode === 'map' && map && at) map.fly(at, 12.5);
    else render();
  });
  for (const key of ['size', 'sort', 'below', 'above']) $(key).addEventListener('change', e => { state[key] = e.target.value; leave(); place = null; save(); render(); });
  $('more').addEventListener('click', showMore);

  async function start() {
    try {
      const [res, stages] = await Promise.all(['index', 'projects'].map(name => fetch(`data/${name}.json`)));
      if (stages.ok) projects = await stages.json();
      if (res.ok) index = await res.json();
    } catch { /* 자료가 아직 없거나 오프라인 */ }
    $('homes-ready').hidden = !index;
    $('homes-empty').hidden = !!index;
    if (!index) return;
    for (const [province, list] of Map.groupBy(index.regions, r => r.province)) {
      const group = document.createElement('optgroup');
      group.label = province;
      group.append(...list.map(r => new Option(r.name, r.code)));
      $('region').append(group);
    }
    if (!regionOf(state.region)) state.region = index.regions[0].code;
    $('updated').textContent = `${index.updated} 갱신`;
    for (const key of ['region', 'size', 'sort', 'below', 'above']) $(key).value = state[key];
    render();
  }
  const ready = start();
  return {
    render, open, fits,
    refresh: () => { me = input(); budgets.clear(); },
    months: () => index.months,
    /** 모든 시군구의 단지. 못 불러온 시군구는 null로 남는다. */
    async all() {
      await ready;
      return Promise.all((index?.regions ?? []).map(r => load(r.code)));
    },
  };
}
