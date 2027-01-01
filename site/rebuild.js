// '몸테크' 화면과 단지 상세의 몸테크 설명: 낡은 단지를 골라 새 아파트와의 값 차이와 위험을 보여 준다
import { RULES, ask, walk } from './ai.js';
import { ENV, eok, esc, median, minutes, points } from './homes.js';
import { pinMap } from './pins.js';

const $ = id => document.getElementById(id);
const MAN = 10000;
const SHOWN = 10, PER_REGION = 2;
const LEGAL_AGE = 30; // 재건축을 추진할 수 있는 나이
const NEW_AGE = 10;   // 이보다 젊으면 새 아파트로 보고 비교한다
const MIN_DEALS = 3;  // 거래가 이보다 적으면 값을 믿기 어렵고 작은 단지일 때가 많다
const LOW_FLOOR = 5;
/** 국토교통부 목록의 단계 번호 → 이름, 점수, 쉬운 설명. Projects.Project와 같은 번호다. */
const STAGES = {
  2: ['정비구역 지정', .7, '재건축할 땅으로 정해진 첫 단계예요. 아직 조합이 없어요.'],
  3: ['추진위원회 구성', .8, '조합을 만들려고 준비하는 단계예요.'],
  4: ['조합설립인가', .9, '주민들이 조합을 세웠어요. 새집까지는 아직 여러 단계가 남았어요.'],
  17: ['사업시행자 지정', .9, '조합 대신 신탁회사 같은 곳이 사업을 맡았어요.'],
  5: ['사업시행인가', 1, '지을 집의 계획을 허가받았어요.'],
  6: ['관리처분인가', 1, '곧 이사를 나가고 헐게 돼요. 들어가 살 수 있는 기간이 짧아요.'],
  7: ['착공', 1, '이미 공사를 시작했어요.'],
};
const STAGE_DATE = '2026년 7월';
/** 후보 점수의 비중. stage 재건축 단계, gap 새 아파트와의 값 차이, age 나이, place 환경, low 층수, deals 거래 수 */
const WEIGHTS = { stage: .25, gap: .25, age: .1, place: .2, low: .1, deals: .1 };
const PLACES = ['전체', '서울', '경기', '인천'];
const SIZES = { '40-999': '40㎡ 이상 모두', '40-60': '40~60㎡', '60-85': '60~85㎡', '85-999': '85㎡ 초과' };
const AGES = { 30: '30년 넘은 곳', 25: '25년 넘은 곳', 40: '40년 넘은 곳' };
const YEARS = {
  5: '5년 안에 새집이 되기는 어려워요. 기간이 짧으면 몸테크보다 지금 살기 좋은 집을 고르는 편이 나아요.',
  10: '10년은 조합이 이미 세워진 단지라야 기대해 볼 만한 기간이에요. 이제 시작하는 단지라면 더 걸려요.',
  15: '15년이면 중간 단계까지는 기다릴 수 있지만, 늦어져도 버틸 수 있을지 함께 생각해 두세요.',
  20: '20년을 버틸 수 있어도 사업이 무산되면 낡은 집에 그대로 남을 수 있어요.',
};

const clamp = x => Math.min(1, Math.max(0, x));
const yearNow = () => new Date().getFullYear();
const ageOf = apt => apt.year ? yearNow() - apt.year : 0;
const dealsOf = apt => apt.homes.reduce((sum, h) => sum + h.c, 0);
/** 거래된 층 가운데 가장 높은 층. 실제 최고 층은 더 높을 수 있다. */
const topFloor = apt => Math.max(...apt.homes.flatMap(h => h.h.map(([, , floor]) => floor)));

const stageOf = apt => STAGES[apt.project?.[2]];
/** 지금 사면 몸테크가 안 되는 까닭. late 곧 헐림, member 조합원이 못 될 수 있음. 괜찮으면 ''. */
function blocked(apt) {
  const stage = apt.project?.[2];
  if (!stage) return '';
  return stage === 6 || stage === 7 ? 'late' : apt.region.area === 'REGULATED' && stage >= 4 ? 'member' : '';
}

/** 같은 동(모자라면 같은 시군구)에 있는 새 아파트의 비슷한 면적 중간값(만원). 세 곳이 안 되면 null. */
function newNearby(apt, home, list) {
  const fresh = list.filter(a => a !== apt && a.year && ageOf(a) <= NEW_AGE);
  for (const [where, near, part] of [[apt.dong, true, fresh.filter(a => a.dong === apt.dong)], [apt.region.name, false, fresh]]) {
    const prices = part.flatMap(a => a.homes.filter(h => Math.abs(h.m - home.m) <= 10).slice(0, 1)).map(h => h.p);
    if (prices.length >= 3) return { where, near, count: prices.length, price: median(prices), gap: median(prices) - home.p };
  }
  return null;
}

function scoreOf(apt, fresh, meanEnv) {
  const top = topFloor(apt);
  const part = {
    stage: stageOf(apt)?.[1] ?? 0,
    // 분담금은 수억원이라 차이가 5억원은 되어야 만점. 시군구 전체와 비교하면 동네 차이가 섞여 절반만 믿는다
    gap: fresh ? clamp(fresh.gap / 50000) * (fresh.near ? 1 : .5) : 0,
    age: clamp((ageOf(apt) - 25) / 20),
    place: ((apt.env ? apt.score : meanEnv) / 100 + (apt.env ? points(apt.env[0], 0) / ENV[0].weight : 0)) / 2,
    low: top <= LOW_FLOOR ? 1 : top <= 15 ? .4 : 0,
    deals: clamp(dealsOf(apt) / 15),
  };
  return Object.entries(WEIGHTS).reduce((sum, [k, w]) => sum + w * part[k], 0);
}

function prompt(apt, home, fresh) {
  return `${apt.region.province} ${apt.region.name} ${apt.dong} "${apt.name}" 아파트를 사서 살면서 재건축을 기다리는 '몸테크'를 해도 괜찮은지 조사해 줘.

알고 있는 정보
- ${apt.year}년 준공(${ageOf(apt)}년), 전용 ${Math.floor(home.m)}㎡, 최근 실거래 ${eok(home.p)}
${stageOf(apt) ? `- 국토교통부가 ${STAGE_DATE}에 공개한 목록의 "${apt.project[3]}" 구역과 이름이 맞음: ${stageOf(apt)[0]} 단계\n` : ''}${fresh ? `- ${fresh.where}의 ${NEW_AGE}년 이내 새 아파트 비슷한 면적 ${fresh.count}곳의 최근 거래 중간값: ${eok(fresh.price)}\n` : ''}${apt.env?.[0] ? `- ${walk(apt.env, 0)}\n` : ''}
이 순서로 짧게 알려 줘.
1. 결론: 해볼 만함, 더 확인 필요, 피하는 게 나음 중 하나와 이유
2. 재건축이나 재개발, 리모델링의 지금 단계와 날짜. 구청 고시나 정비사업 정보몽땅을 먼저 찾아 줘. 소문만 있으면 그렇다고 써 줘.
3. 지금 사도 조합원이 되어 새 아파트를 받을 수 있는지. 투기과열지구의 조합원 지위 양도 제한, 현금청산, 토지거래허가를 확인해 줘.
4. 세대수, 용적률, 대지지분, 상가 문제로 본 사업성
5. 예상 분담금과 재건축부담금. 공식 추정치가 없으면 비슷한 단지의 사례와 차이점
6. 새집까지 걸릴 기간을 빠를 때, 보통, 늦을 때로 나누고 이주할 때 살 곳에 드는 돈
7. 사는 동안 겪을 불편: 주차, 배관과 녹물, 엘리베이터, 층간소음
8. 무산되거나 늦어질 만한 이유와 계약 전에 구청과 조합에 물어볼 질문 5가지

${RULES} 이름이 비슷한 다른 단지와 헷갈리지 않았는지 주소로 확인해 줘.`;
}

const row = (name, value) => `<div><dt>${name}</dt><dd>${value}</dd></div>`;

/** 단지 상세의 '몸테크로 본다면'. 낡지 않은 단지에는 아무것도 넣지 않는다. */
export function rebuildBox(box, apt, home, list) {
  const age = ageOf(apt);
  if (age < LEGAL_AGE - 5) return;
  const fresh = newNearby(apt, home, list), top = topFloor(apt), seoul = apt.region.province === '서울';
  const gap = !fresh ? '근처에서 거래된 새 아파트가 적어 값을 비교하지 못했어요.'
    : fresh.gap > 0 ? `새집을 받을 때 더 내는 돈(분담금)이 <b>${eok(fresh.gap)}</b>을 넘으면, 지금 새 아파트를 사는 것보다 돈이 더 들어요. 기다리는 동안의 이자와 이사비, 재건축부담금까지 생각하면 여유는 더 작아요.`
    : '근처 새 아파트보다 싸지 않아요. 재건축 기대가 이미 값에 들어 있을 수 있어요.';
  const stage = stageOf(apt), block = blocked(apt);
  const member = '조합설립인가 뒤에 사면 새 아파트를 못 받고 돈으로만 돌려받을 수 있어요(현금청산). 파는 사람이 10년 보유하고 5년 거주한 1주택자인 경우처럼 예외도 있어요.';
  box.innerHTML = `<h3>몸테크로 본다면</h3>
    ${block ? `<p class="verdict bad">${block === 'late' ? '들어가 살며 기다리기에는 늦었어요' : '지금 사면 새집을 못 받을 수 있어요'}</p>` : ''}
    <dl>${stage ? row(`재건축 단계<small>${STAGE_DATE} 공개 자료</small>`, `${stage[0]}<small>${esc(apt.project[3])}</small>`) : ''}${row('지은 지', `${age}년<small>${age >= LEGAL_AGE ? '재건축을 추진할 수 있는 나이' : `재건축 추진까지 약 ${LEGAL_AGE - age}년 남음`}</small>`)}
    ${fresh ? row(`근처 새 아파트<small>${esc(fresh.where)}, ${NEW_AGE}년 이내 ${fresh.count}곳 중간값</small>`, `${eok(fresh.price)}<small>${fresh.gap > 0 ? `${eok(fresh.gap)} 비쌈` : '이 집보다 싸거나 같음'}</small>`) : ''}
    ${row('거래된 가장 높은 층', `${top}층<small>${top <= LOW_FLOOR ? '낮은 단지라면 새로 지을 여유가 큰 편' : top > 15 ? '이미 높으면 새로 지을 여유가 작은 편' : '층수만으로는 알기 어려움'}</small>`)}</dl>
    ${stage ? `<p class="why">${stage[2]} 단지 이름으로 맞춘 결과라 같은 곳이 맞는지 주소로 확인하세요.</p>` : ''}
    <p class="why">${gap}${fresh && !fresh.near ? ' 같은 동에 새 아파트가 적어 시군구 전체와 비교했으니, 동네 차이도 섞여 있어요.' : ''}</p>
    <ul class="tips">${apt.region.area === 'REGULATED' ? `<li><b>${block ? '파는 사람이 예외에 해당하는지 계약 전에 조합에 꼭 확인하세요.' : '조합이 세워졌는지 꼭 먼저 확인하세요.'}</b> 이곳은 투기과열지구라, ${member}</li><li>토지거래허가구역이라 허가를 받고 직접 들어가 살아야 해요.</li>` : '<li>조합이 세워졌는지, 지금 사도 조합원이 될 수 있는지 조합과 구청이나 시청에 확인하세요.</li>'}
    <li>${stage ? '자료가 나온 뒤에 단계가 바뀌었을 수 있어요.' : `국토교통부 목록(${STAGE_DATE})에서 이 단지를 찾지 못했어요. 아직 시작하지 않았거나 이름이 달라서 못 찾은 것일 수 있어요.`} ${seoul ? '<a href="https://cleanup.seoul.go.kr" target="_blank" rel="noopener">정비사업 정보몽땅</a>에서 지금 단계를 찾아보고, 없으면 구청에 물어보세요.' : '시청이나 구청의 재건축 담당 부서에 물어보세요.'}</li></ul><div data-ask></div>
    <p class="hint">이 단지의 정보만 보내고 내 소득과 예산은 보내지 않아요.</p>`;
  ask(box.querySelector('[data-ask]'), prompt(apt, home, fresh), '재건축 단계와 위험 조사하기');
}

export function setupRebuild({ state, save, input, maxAffordable, homes, AREAS, onPlan }) {
  const wait = state.wait = { place: '전체', size: '40-999', age: '30', years: '15', ...state.wait };
  if (!PLACES.includes(wait.place)) wait.place = '전체';
  if (!SIZES[wait.size]) wait.size = '40-999';
  if (!AGES[wait.age]) wait.age = '30';
  if (!YEARS[wait.years]) wait.years = '15';
  const pins = pinMap($('wait-map'), { onPick: ({ apt, home }) => homes.open(apt, home) });
  let apts = null, lost = 0, ticket = 0;

  const fill = (id, options) => $(id).replaceChildren(...options.map(([value, text]) => new Option(text, value)));
  fill('wait-place', PLACES.map(p => [p, p]));
  fill('wait-size', Object.entries(SIZES));
  fill('wait-age', ['25', '30', '40'].map(a => [a, AGES[a]]));
  fill('wait-years', Object.keys(YEARS).map(y => [y, `${y}년쯤`]));
  for (const key of Object.keys(wait)) $(`wait-${key}`).value = wait[key];

  function choose() {
    const own = input(), budget = {}, [min, max] = wait.size.split('-').map(Number), found = [];
    let skipped = 0;
    for (const area of Object.keys(AREAS)) {
      const q = maxAffordable(own, area);
      if (q) budget[area] = JSON.parse(q).price / MAN;
    }
    for (const [region, list] of Map.groupBy(apts, a => a.region)) {
      const top = budget[region.area];
      if (!top || wait.place !== '전체' && region.province !== wait.place) continue;
      const scored = list.filter(a => a.env), mean = scored.reduce((sum, a) => sum + a.score, 0) / (scored.length || 1);
      for (const apt of list) {
        if (ageOf(apt) < wait.age || dealsOf(apt) < MIN_DEALS) continue;
        const fit = apt.homes.filter(h => h.m > min && h.m <= max && h.p <= top && homes.fits(h));
        if (!fit.length) continue;
        const home = fit.reduce((a, b) => b.c > a.c || b.c === a.c && b.p > a.p ? b : a), fresh = newNearby(apt, home, list);
        if (fresh && fresh.gap <= 0) continue; // 새 아파트보다 싸지 않으면 기다릴 까닭이 없다
        if (blocked(apt)) { skipped++; continue; }
        found.push({ apt, home, fresh, score: scoreOf(apt, fresh, mean) });
      }
    }
    found.sort((a, b) => b.score - a.score);
    const used = new Map();
    const best = found.filter(({ apt }) => {
      const n = used.get(apt.region) ?? 0;
      used.set(apt.region, n + 1);
      return n < PER_REGION;
    }).slice(0, SHOWN);
    return { found, best, skipped };
  }

  function render() {
    $('wait-years-hint').textContent = YEARS[wait.years];
    if (!apts) return;
    homes.refresh();
    const { found, best, skipped } = choose();
    $('wait-list').replaceChildren(...best.map(({ apt, home, fresh }, i) => {
      const li = document.createElement('li'), button = document.createElement('button');
      button.type = 'button';
      button.innerHTML = `<b>${i + 1}. ${esc(apt.name)}</b><b>${eok(home.p)}</b><span>${esc(apt.region.name)} ${esc(apt.dong)} · ${Math.floor(home.m)}㎡</span><span>${ageOf(apt)}년 됨</span>
        <span class="wide">${stageOf(apt) ? `재건축 ${stageOf(apt)[0]} · ` : ''}${fresh ? `${fresh.near ? '같은 동' : '같은 시군구'} 새 아파트보다 ${eok(fresh.gap)} 쌈` : '비교할 새 아파트 적음'}${apt.env?.[0] ? ` · 지하철역 ${minutes(apt.env[0][0])}분` : ''} · 최근 거래 ${dealsOf(apt)}건</span>`;
      button.addEventListener('click', () => pins.focus({ apt, home }));
      li.append(button);
      return li;
    }));
    $('wait-summary').textContent = (best.length
      ? `예산 안의 낡은 단지 ${found.length.toLocaleString('ko-KR')}곳 가운데 먼저 살펴볼 ${best.length}곳이에요. 재건축 단계가 적혀 있지 않은 곳은 진행 중인지 확인되지 않은 곳이에요.`
      : '조건에 맞는 단지가 없어요. 나이나 지역, 집 크기를 넓혀 보세요.') + (skipped ? ` 이미 많이 진행되어 지금 사면 새집을 못 받거나 곧 이사를 나가야 할 수 있는 ${skipped}곳은 뺐어요.` : '') + (lost ? ` 지역 ${lost}곳은 자료를 불러오지 못해 빠졌어요.` : '');
    if (state.plan === 'wait') pins.show(best);
  }

  $('wait').addEventListener('submit', async e => {
    e.preventDefault();
    const turn = ++ticket;
    $('wait-go').disabled = true;
    $('wait-summary').textContent = '수도권 거래 자료를 불러오는 중이에요.';
    const loaded = await homes.all();
    if (turn !== ticket) return;
    $('wait-go').disabled = false;
    lost = loaded.filter(list => !list).length;
    if (!loaded.length || lost === loaded.length) {
      $('wait-summary').textContent = '자료를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.';
      return;
    }
    apts = loaded.flatMap(list => list ?? []);
    $('wait-go').hidden = !lost;
    render();
  });
  $('wait').addEventListener('input', ({ target: el }) => {
    wait[el.id.replace('wait-', '')] = el.value;
    save();
    render();
  });

  function showPlan() {
    for (const b of $('plans').children) b.setAttribute('aria-pressed', b.dataset.plan === state.plan);
    $('plan-live').hidden = state.plan !== 'live';
    $('plan-wait').hidden = state.plan !== 'wait';
  }
  if (state.plan !== 'wait') state.plan = 'live';
  $('plans').addEventListener('click', ({ target: { dataset } }) => {
    if (!dataset.plan) return;
    state.plan = dataset.plan;
    save();
    showPlan();
    onPlan();
    render();
  });
  showPlan();
  return render;
}
