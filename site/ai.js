// '추천' 화면과 단지 평가: 후보는 기기 안에서 고르고, 질문은 사용자가 누를 때만 Claude로 연다
import { ENV, eok, esc, minutes, points } from './homes.js';
import { pinMap } from './pins.js';

const $ = id => document.getElementById(id);
const MAN = 10000;
const LINK_MAX = 15000; // 주소가 이보다 길면 잘릴 수 있어 붙여 넣게 한다
const SHOWN = 20, PER_REGION = 2;
/** 후보 점수의 비중. env 생활시설, rail 지하철역, fresh 준공 연도, deals 거래 수 */
const GOALS = {
  balance: ['골고루', { env: .45, fresh: .25, deals: .3 }],
  rail: ['지하철 출퇴근', { env: .15, rail: .6, fresh: .1, deals: .15 }],
  fresh: ['새 아파트', { env: .25, fresh: .6, deals: .15 }],
  deals: ['나중에 팔기 쉬운 곳', { env: .3, fresh: .1, deals: .6 }],
};
const SIZES = { '40-999': '40㎡ 이상 모두', '40-60': '40~60㎡', '60-85': '60~85㎡', '85-999': '85㎡ 초과' };
const PLACES = ['전체', '서울', '경기', '인천'];
const YEARS = ['3', '5', '10'];

export const RULES = `웹을 검색해서 답하고, 사실마다 출처 링크와 날짜를 붙여 줘. 찾지 못한 것은 추측하지 말고 "못 찾음"이라고 써 줘. 확인된 사실, 사람들의 의견, 네 판단을 구분해 줘. 나는 부동산을 거의 모르니 쉬운 말로 쓰고, 어려운 말은 바로 풀어 줘.`;

export const walk = (env, i) => env[i] ? `${ENV[i].name} ${env[i][1]} 걸어서 약 ${minutes(env[i][0])}분` : `${ENV[i].name} 3km 안에 없음`;

function reviewPrompt(apt, home) {
  return `${apt.region.province} ${apt.region.name} ${apt.dong} "${apt.name}" 아파트를 실제로 사는 사람들이 어떻게 평가하는지 찾아 줘.

알고 있는 정보
- ${apt.year ? `${apt.year}년 준공, ` : ''}전용 ${Math.floor(home.m)}㎡
- 최근 실거래: ${home.h.map(([date, price, floor]) => `${date} ${eok(price)}(${floor}층)`).join(', ')}
${apt.env ? `- 직선거리로 어림한 거리: ${apt.env.map((_, i) => walk(apt.env, i)).join(', ')}\n` : ''}
이 순서로 짧게 알려 줘.
1. 한 줄 평가
2. 좋다는 점과 아쉽다는 점을 각각 3개까지. 여러 사람이 말한 것과 한두 명이 말한 것을 구분해 줘.
3. 세대수, 주차, 관리비, 소음, 언덕, 학교
4. 주변 개발이나 재건축 계획과 지금 단계
5. 지금 나온 매물의 값과 최근 실거래가의 차이
6. 집을 보러 가서 확인할 것 5가지

${RULES} 이름이 비슷한 다른 단지와 헷갈리지 않았는지 주소로 확인해 줘.`;
}

/** 보낼 내용을 먼저 보여 주고, 누르면 복사한 뒤 Claude를 연다. */
export function ask(box, prompt, label) {
  const query = encodeURIComponent(prompt), fits = query.length <= LINK_MAX;
  box.innerHTML = `<details class="help"><summary>보내는 내용 보기</summary><p class="prompt">${esc(prompt)}</p></details>
    <a class="button" href="https://claude.ai/new${fits ? `?q=${query}` : ''}" target="_blank" rel="noopener">${label}</a>
    <p class="hint" role="status">Claude 앱이나 웹이 열려요. 거기서 보내기를 눌러야 답이 나오고, 쓰고 있는 Claude 요금제의 사용량이 줄어요.</p>`;
  box.querySelector('a').addEventListener('click', () => {
    const status = box.querySelector('[role=status]');
    const failed = () => { status.textContent = '질문을 복사하지 못했어요. Claude 입력창이 비어 있으면 위의 보내는 내용을 직접 복사해 넣으세요.'; };
    if (!navigator.clipboard) return failed();
    navigator.clipboard.writeText(prompt).then(() => {
      status.textContent = '질문을 복사해 두었어요. Claude 입력창이 비어 있으면 붙여 넣고 보내세요.';
    }, failed);
  });
}

/** 단지 상세의 '사는 사람들의 평가' */
export function reviewBox(box, apt, home) {
  box.innerHTML = `<h3>사는 사람들의 평가</h3>
    <p class="why">후기, 소음, 주차, 개발 계획처럼 거래 자료에 없는 내용을 Claude가 웹에서 찾아 정리해요.</p><div></div>
    <p class="hint">이 단지의 정보만 보내고 내 소득과 예산은 보내지 않아요.</p>`;
  ask(box.querySelector('div'), reviewPrompt(apt, home), '이 아파트 평가 찾기');
}

export function setupAdvice({ state, save, input, maxAffordable, won, homes, AREAS }) {
  const wish = state.wish = { goal: 'balance', size: '40-999', place: '전체', years: '5', work: '', ...state.wish };
  if (!GOALS[wish.goal]) wish.goal = 'balance';
  if (!SIZES[wish.size]) wish.size = '40-999';
  if (!PLACES.includes(wish.place)) wish.place = '전체';
  if (!YEARS.includes(wish.years)) wish.years = '5';
  const pins = pinMap($('advice-map'), { onPick: ({ apt, home }) => homes.open(apt, home) });
  let apts = null, lost = 0, ticket = 0;

  const fill = (id, options) => $(id).replaceChildren(...options.map(([value, text]) => new Option(text, value)));
  fill('wish-goal', Object.entries(GOALS).map(([id, [name]]) => [id, name]));
  fill('wish-size', Object.entries(SIZES));
  fill('wish-place', PLACES.map(p => [p, p]));
  fill('wish-years', YEARS.map(y => [y, `${y}년쯤`]));
  for (const key of Object.keys(wish)) if ($(`wish-${key}`)) $(`wish-${key}`).value = wish[key];

  /** 예산 상한의 70% 이상인 집 가운데 점수가 높은 단지. 한 지역에 몰리지 않게 나눈다. */
  function choose(budgets) {
    const [min, max] = wish.size.split('-').map(Number), weights = GOALS[wish.goal][1];
    const now = new Date().getFullYear(), found = [], average = new Map();
    for (const [region, list] of Map.groupBy(apts.filter(a => a.env), a => a.region)) {
      average.set(region, { env: list.reduce((s, a) => s + a.score, 0) / list.length, rail: list.reduce((s, a) => s + points(a.env[0], 0), 0) / list.length });
    }
    for (const apt of apts) {
      const top = budgets[apt.region.area]?.price / MAN;
      if (!top || wish.place !== '전체' && apt.region.province !== wish.place) continue;
      const fit = apt.homes.filter(h => h.m > min && h.m <= max && h.p <= top && h.p >= top * .7 && homes.fits(h));
      if (!fit.length) continue;
      const home = fit.reduce((a, b) => b.c > a.c || b.c === a.c && b.p > a.p ? b : a);
      const deals = apt.homes.reduce((sum, h) => sum + h.c, 0), mean = average.get(apt.region);
      const part = {
        env: (apt.env ? apt.score : mean?.env ?? 0) / 100,
        rail: (apt.env ? points(apt.env[0], 0) : mean?.rail ?? 0) / ENV[0].weight,
        fresh: apt.year ? Math.max(0, 1 - (now - apt.year) / 40) : 0,
        deals: Math.min(1, deals / 10),
      };
      found.push({ apt, home, deals, score: Object.entries(weights).reduce((sum, [k, w]) => sum + w * part[k], 0) });
    }
    found.sort((a, b) => b.score - a.score);
    const used = new Map(), best = [];
    for (const x of found) {
      const n = used.get(x.apt.region) ?? 0;
      if (n >= PER_REGION) continue;
      used.set(x.apt.region, n + 1);
      if (best.push(x) === SHOWN) break;
    }
    return { found, best };
  }

  function advicePrompt(budgets, { found, best }) {
    const areas = Object.entries(budgets).filter(([id]) => found.some(x => x.apt.region.area === id));
    const counts = [...Map.groupBy(found, x => x.apt.region.name)].sort((a, b) => b[1].length - a[1].length).slice(0, 8);
    return `내 예산으로 어느 지역의 어떤 아파트를 사는 게 나은지, 앞으로를 보면 어떻게 하는 게 좋은지 분석해 줘.

내 상황
- 집이 없고, 사서 직접 살 거야. ${wish.years}년쯤 살 계획이야.
${areas.map(([id, q]) => `- ${AREAS[id][0]} 예산: 집값 최대 ${won(q.price)} (대출 ${won(q.loan)}, 매달 ${won(q.monthly)}씩 ${q.term}년)`).join('\n')}
- 중요하게 보는 것: ${GOALS[wish.goal][0]}
- 원하는 전용면적: ${SIZES[wish.size]}, 지역: ${wish.place === '전체' ? '수도권 전체' : wish.place}
${wish.work.trim() ? `- 출근하는 곳: ${wish.work.trim()}\n` : ''}
최근 ${homes.months()}개월 실거래에서 앱이 고른 후보
${best.map(({ apt, home, deals }, i) => `${i + 1}. ${apt.region.name} ${apt.dong} ${apt.name}, ${apt.year || '?'}년, ${Math.floor(home.m)}㎡ ${eok(home.p)}, 단지 거래 ${deals}건${apt.env?.[0] ? `, ${apt.env[0][1]} ${minutes(apt.env[0][0])}분` : ''}`).join('\n')}
예산에 맞는 단지가 많은 곳: ${counts.map(([name, list]) => `${name} ${list.length}곳`).join(', ')}

이 순서로 알려 줘.
1. 결론: 추천 지역 2~3곳과 그 안에서 먼저 볼 단지, 이유 한 줄씩
2. 지역별 앞날: 교통, 일자리, 새 아파트 공급, 재건축 계획. 계획만 있는 것과 공사 중인 것을 구분해 줘.
3. 후보 비교표. 피하는 게 나은 단지는 이유도 알려 줘. 후보에 없어도 더 나은 단지가 있으면 추가해 줘.
4. 지금 사기, 기다리기, 예산을 낮춰 사기의 장단점. 금리가 2%p 오르거나 집값이 10% 내려도 괜찮은지도 봐 줘.
5. 다음에 할 일 3가지

${RULES} 집값은 아무도 확실히 맞힐 수 없으니 전망마다 근거와 반대 근거, 얼마나 확신하는지를 함께 써 줘.`;
  }

  function render() {
    $('advice-sample').hidden = state.own;
    if (!apts) return;
    homes.refresh();
    const own = input(), budgets = {};
    for (const area of Object.keys(AREAS)) {
      const q = maxAffordable(own, area);
      if (q) budgets[area] = JSON.parse(q);
    }
    const result = choose(budgets), { best, found } = result;
    $('advice-list').replaceChildren(...best.map(({ apt, home, deals }, i) => {
      const li = document.createElement('li'), button = document.createElement('button');
      button.type = 'button';
      button.innerHTML = `<b>${i + 1}. ${esc(apt.name)}</b><b>${eok(home.p)}</b><span>${esc(apt.region.name)} ${esc(apt.dong)} · ${Math.floor(home.m)}㎡</span><span>${apt.year ? `${apt.year}년` : ''}</span>
        <span class="wide">${apt.env ? `${apt.env[0] ? `지하철역 ${minutes(apt.env[0][0])}분` : '3km 안에 지하철역 없음'} · 환경 ${apt.score}점` : '위치 모름'} · 최근 거래 ${deals}건</span>`;
      button.addEventListener('click', () => pins.focus({ apt, home }));
      li.append(button);
      return li;
    }));
    $('advice-summary').textContent = (best.length
      ? `예산에 맞는 단지 ${found.length.toLocaleString('ko-KR')}곳 가운데 조건에 가까운 ${best.length}곳이에요. 목록에서 누르면 지도가 그곳으로 이동해요.`
      : '조건에 맞는 단지가 없어요. 집 크기나 지역을 넓혀 보세요.') + (lost ? ` 지역 ${lost}곳은 자료를 불러오지 못해 빠졌어요.` : '');
    if (state.plan === 'live') pins.show(best); // 몸테크를 보는 동안에는 지도 자리가 숨어 있다
    $('advice-more').hidden = !best.length;
    if (best.length) ask($('advice-ask'), advicePrompt(budgets, result), 'Claude에게 분석 받기');
  }

  $('wish').addEventListener('submit', async e => {
    e.preventDefault();
    const turn = ++ticket;
    $('advice-go').disabled = true;
    $('advice-summary').textContent = '수도권 거래 자료를 불러오는 중이에요.';
    const loaded = await homes.all();
    if (turn !== ticket) return;
    $('advice-go').disabled = false;
    lost = loaded.filter(list => !list).length;
    if (!loaded.length || lost === loaded.length) {
      $('advice-summary').textContent = '자료를 불러오지 못했어요. 인터넷 연결을 확인하고 다시 눌러 주세요.';
      return;
    }
    apts = loaded.flatMap(list => list ?? []);
    $('advice-go').hidden = !lost;
    render();
  });
  $('wish').addEventListener('input', ({ target: el }) => {
    wish[el.id.replace('wish-', '')] = el.value;
    save();
    render();
  });
  return render;
}
