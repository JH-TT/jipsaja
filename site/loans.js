import { loanOffers, policyRulesAsOf } from './engine.js';

const $ = id => document.getElementById(id);
const MAN = 10000;
const SAMPLE = { status: 'SINGLE', age: 32, children: 0, newborn: false, caresFamily: false, applicantIncome: 0, netAssets: 20000 };
const MONEY = ['applicantIncome', 'netAssets'];
const PRODUCTS = {
  BANK: { name: '은행 주택담보대출', about: '소득이나 집값 제한이 없는 일반 대출이에요. 금리는 내 조건에 넣은 값으로 계산했어요.' },
  DIDIMDOL: { name: '디딤돌대출', about: '정부 기금으로 빌려 금리가 낮아요. 시세 5억원(신혼이나 2자녀 이상은 6억원) 이하 집에 쓸 수 있고, 한 달 안에 들어가 2년 이상 살아야 해요.',
    extra: '청약저축을 5년 넘게 부었다면 금리가 0.3~0.5%p 더 내려갈 수 있어요. 신혼과 생애최초 우대는 처음 5년만 적용됩니다.',
    link: ['디딤돌대출 안내(주택도시기금)', 'https://nhuf.molit.go.kr/FP/FP05/FP0503/FP05030101.jsp'] },
  NEWBORN: { name: '신생아 특례 디딤돌', about: '2년 안에 아이를 낳은 가구를 위한 디딤돌대출이에요. 시세 9억원 이하 집에 쓸 수 있어요.',
    extra: '이 금리는 처음 5년 동안만 적용되고, 그 뒤에는 올라가요.',
    link: ['신생아 특례 안내(주택도시기금)', 'https://nhuf.molit.go.kr/FP/FP05/FP0503/FP05030801.jsp'] },
  BOGEUMJARI: { name: '보금자리론', about: '만기까지 금리가 바뀌지 않는 정책대출이에요. 6억원 이하 집에 쓸 수 있어요.',
    extra: '2027년 1월 금리이고 매달 바뀌어요. 디딤돌대출과 함께 받을 수 있는 경우도 있으니 상담 때 물어보세요.',
    link: ['보금자리론 안내(한국주택금융공사)', 'https://bank.hf.go.kr/'] },
};

/** app.js가 상태와 표시 함수를 넘겨 준다. 돌려준 함수를 부르면 화면을 다시 그린다. */
export function setupLoans({ state, save, input, won, row, costs, comma, digits, formatMoney, AREAS, LIMITS, jeonseNotes, onArea }) {
  state.home = { ...SAMPLE, ...state.home };
  let price = 0;

  const WHY = { ...LIMITS,
    LTV: q => `집값의 ${q.ltv}%까지만 빌릴 수 있는 규제(LTV)에 걸렸어요.`,
    DSR: () => '소득 대비 상환액 규제(DSR)에 걸렸어요.',
    PRICE_CAP: () => '수도권의 집값별 대출 한도에 걸렸어요.',
    MONTHLY: () => '내 조건에서 직접 정한 월 상환액에 걸렸어요.',
    DTI: () => '소득에 비해 갚을 돈이 많아지지 않게 막는 규제(DTI)에 걸렸어요.',
    PRODUCT_CAP: () => '이 상품이 빌려주는 최대 금액이에요.',
  };
  const BLOCKS = {
    INCOME: n => `연소득 ${won(n)} 이하만 받을 수 있어요.`,
    ASSETS: n => `순자산 ${won(n)} 이하만 받을 수 있어요.`,
    AGE: n => `혼자 사는 미혼 세대주는 만 ${n}세부터 받을 수 있어요.`,
    NO_NEWBORN: () => '2년 안에 태어난 아이가 있어야 해요.',
    PRICE: n => `${won(n)} 이하 집만 가능해요.`,
    SIZE: n => `전용 ${n}㎡ 이하 집만 가능해요.`,
  };

  const couple = () => state.home.status !== 'SINGLE';
  function offers(changes = {}) {
    const h = state.home, me = { ...input(), ...changes };
    const applicant = couple() && h.applicantIncome ? Math.min(h.applicantIncome * MAN, me.income) : me.income;
    const list = JSON.parse(loanOffers(me, { ...h, applicantIncome: applicant, netAssets: h.netAssets * MAN },
      state.area, price * MAN, Number($('loan-size').value)));
    return list.sort((a, b) => (b.quote?.loan ?? -1) - (a.quote?.loan ?? -1)
      || (a.quote?.monthly ?? 0) - (b.quote?.monthly ?? 0));
  }
  const percent = n => `${Number(n.toFixed(2))}%`;

  function offerHtml({ product, rate, blocks, quote: q }, first) {
    const { name, about, extra, link } = PRODUCTS[product];
    const more = `<p>${about}</p>${extra ? `<p>${extra}</p>` : ''}${link ? `<p><a href="${link[1]}" rel="noopener">${link[0]}</a></p>` : ''}`;
    if (!q?.loan) {
      const why = blocks.length ? blocks.map(b => BLOCKS[b.reason](b.limit)).join(' ')
        : q ? '이 조건에서는 빌릴 수 있는 금액이 없어요.' : '자격은 되지만 모은 돈으로 살 수 있는 집이 없어요.';
      return `<details class="sum"><summary><span>${name}</span><span>받을 수 없음</span></summary><div class="offer"><p>${why}</p>${more}</div></details>`;
    }
    const house = price
      ? row(q.shortfall ? '모자란 돈' : '필요한 내 돈', `<span${q.shortfall ? ' class="bad"' : ''}>${won(q.shortfall || q.requiredCash)}</span>`)
      : row('살 수 있는 집값', won(q.price));
    return `<details class="sum"${first ? ' open' : ''}><summary><span>${name}</span><span>${won(q.loan)}</span></summary><div class="offer">
      <dl>${row('금리', `연 ${percent(rate)}`)}${row(`매달 갚을 돈(${q.term}년)`, won(q.monthly))}${house}</dl>${costs(q)}
      <p>${WHY[q.limit](q)}</p>${more}</div></details>`;
  }

  function render() {
    $('loan-areas').innerHTML = Object.entries(AREAS).map(([id, [name]]) =>
      `<button type="button" data-area="${id}" aria-pressed="${id === state.area}">${name}</button>`).join('');
    const list = offers(), ready = list.filter(o => o.quote?.loan), best = ready[0];
    if (!best) {
      $('loan-best').innerHTML = '<p class="lead">지금 조건으로는</p><p class="big">받을 수 있는 대출이 없어요</p><p class="why"><a href="#profile">내 조건</a>에서 소득과 쓸 수 있는 돈을 확인해 보세요.</p>';
    } else {
      const low = ready.reduce((a, b) => (b.rate < a.rate ? b : a));
      const notes = [];
      const share = Math.round(best.quote.monthly * 12 * 100 / (input().income || 1));
      notes.push(`매달 ${won(best.quote.monthly)}씩 갚아야 하고, 세전 소득의 ${share}%예요.${share >= 30 ? ' 생활비가 빠듯할 수 있으니 최대 금액을 다 빌리기 전에 꼭 따져 보세요.' : ''}`);
      if (low !== best) notes.push(`금리는 ${PRODUCTS[low.product].name}이 연 ${percent(low.rate)}로 가장 낮아요. 금액이 충분하다면 이쪽이 이자를 덜 내요.`);
      if (state.profile.existingPay) {
        const gain = (offers({ existingPay: 0 })[0].quote?.loan ?? 0) - best.quote.loan;
        if (gain > 0) notes.push(`지금 있는 대출을 먼저 다 갚으면 ${won(gain)}까지 더 빌릴 수 있어요. 갚느라 모은 돈이 줄어드는 것은 반영하지 않았어요.`);
      }
      $('loan-best').innerHTML = `<p class="lead">받을 수 있는 최대 대출</p><p class="big">${won(best.quote.loan)}</p>
        <p class="hint">${PRODUCTS[best.product].name}, ${price ? `${won(price * MAN)} 집을 살 때` : `${won(best.quote.price)} 집을 살 때`}</p>
        ${notes.map(n => `<p class="why">${n}</p>`).join('')}${jeonseNotes(best.quote.price)}`;
    }
    $('loan-list').innerHTML = list.map(o => offerHtml(o, o === best)).join('');
    $('loan-sample').hidden = !!state.homeOwn && state.own;
    for (const el of document.querySelectorAll('[data-when]')) {
      el.hidden = (el.dataset.when === 'couple') !== couple();
    }
  }

  function fill() {
    for (const k of ['status', 'age', 'children']) $(k).value = state.home[k];
    for (const k of MONEY) $(k).value = state.home[k] ? comma(state.home[k]) : '';
    for (const k of ['newborn', 'caresFamily']) $(k).checked = state.home[k];
  }

  $('household').addEventListener('submit', e => e.preventDefault());
  $('household').addEventListener('input', ({ target: el }) => {
    const h = state.home;
    if (MONEY.includes(el.id)) h[el.id] = formatMoney(el);
    else if (el.type === 'checkbox') h[el.id] = el.checked;
    else if (el.id === 'age') {
      const age = digits(el.value), valid = age >= 19 && age <= 100;
      el.setAttribute('aria-invalid', !valid);
      if (!valid) return;
      h.age = age;
    } else h[el.id] = el.id === 'children' ? Number(el.value) : el.value;
    state.homeOwn = true;
    save();
    render();
  });
  $('loan-house').addEventListener('submit', e => e.preventDefault());
  $('loan-house').addEventListener('input', ({ target: el }) => {
    if (el.id === 'loan-price') {
      price = formatMoney(el);
      $('loan-price-hint').textContent = price ? won(price * MAN) : '비워 두면 모은 돈으로 살 수 있는 가장 비싼 집으로 계산해요.';
    }
    $('loan-size-field').hidden = !price;
    render();
  });
  $('loan-areas').addEventListener('click', e => {
    if (!e.target.dataset.area) return;
    onArea(e.target.dataset.area);
    render();
    $('loan-areas').querySelector(`[data-area=${state.area}]`).focus();
  });

  $('policy-rules').textContent = policyRulesAsOf();
  fill();
  return render;
}
