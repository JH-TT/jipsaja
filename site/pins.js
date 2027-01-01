// 고른 단지 몇 곳을 번호와 함께 지도에 보여 준다. 어떤 단지인지는 부르는 쪽이 정한다.
import { eok, esc } from './homes.js';

const WIDTH = 50, HEIGHT = 44; // 핀이 이보다 가까우면 겹친다(px)
const CLOSE = 16; // 목록에서 고른 단지를 볼 때의 배율
const APART = 15.5; // 이만큼 확대하면 겹쳐도 따로 그린다

/** 지금 배율에서 겹치는 핀끼리 묶는다. */
function cluster(pins, zoom) {
  const scale = 512 * 2 ** zoom / 360, groups = [];
  for (const pin of pins) {
    const near = zoom < APART && groups.find(([first]) => Math.abs(first.at[1] - pin.at[1]) * scale < WIDTH
      && Math.abs(first.at[0] - pin.at[0]) * scale / Math.cos(pin.at[0] * Math.PI / 180) < HEIGHT);
    if (near) near.push(pin);
    else groups.push([pin]);
  }
  return groups;
}

/** 목록에서 고른 단지의 이름과 버튼. 지도 바로 위에 두고, 이 자리로 화면을 옮긴다. */
export function spotCard(box, { apt, home }, { number = '', back, onBack, onOpen }) {
  box.innerHTML = `<p><b>${number}${esc(apt.name)}</b><span>${esc(apt.region.name)} ${esc(apt.dong)} · ${Math.floor(home.m)}㎡ · ${eok(home.p)}</span></p>
    <button type="button" class="quiet">${back}</button><button type="button">자세히 보기</button>`;
  const [backButton, openButton] = box.querySelectorAll('button');
  backButton.addEventListener('click', onBack);
  openButton.addEventListener('click', onOpen);
  box.hidden = false;
  box.scrollIntoView({ behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth', block: 'start' });
  openButton.focus({ preventScroll: true });
}

/** box가 화면에 보일 때 show를 부른다. onPick은 핀을 누르면 { apt, home }을 받는다. */
export function pinMap(box, { onPick }) {
  const card = document.createElement('div'), area = document.createElement('div'), note = document.createElement('p');
  card.className = 'spot';
  card.hidden = true;
  area.className = 'map';
  note.className = 'hint';
  box.replaceChildren(card, area, note);
  let opening = null, map = null, pins = [], last = '', turn = 0, chosen = null;

  const open = () => opening ??= import('./map.js')
    .then(({ createMap }) => createMap(area, { center: [126.99, 37.55], zoom: 8.5, inPage: true, onMove: draw }))
    .then(made => map = made)
    .catch(() => { opening = null; return null; });

  function draw() {
    map?.draw(cluster(pins, map.zoom()).map(group => group.length === 1 ? { ...group[0], chosen: group[0].id === chosen } : {
      chosen: group.some(pin => pin.id === chosen),
      id: group.map(pin => pin.id).join(), at: group[0].at, top: group.slice(0, group.length > 3 ? 2 : 3).map(pin => pin.top).join('·') + (group.length > 3 ? '…' : ''), bottom: `${group.length}곳`, on: true,
      label: `${group.map(pin => pin.label).join(' / ')}. 누르면 확대해요`, pick: () => map.fit(group.map(pin => pin.at), 16),
    }));
  }

  function clear() {
    chosen = null;
    card.hidden = true;
  }

  return {
    /** 목록에서 고른 단지로 지도를 옮긴다. 위치를 모르거나 지도를 못 쓰면 바로 onPick을 부른다. */
    async focus(item) {
      const pin = pins.find(p => p.id === item.apt.id);
      if (!pin || !await open()) return onPick(item);
      chosen = pin.id;
      spotCard(card, item, {
        number: `${pin.top}. `, back: '전체 보기', onOpen: () => onPick(item),
        onBack: () => { clear(); map.fit(pins.map(p => p.at)); draw(); },
      });
      draw();
      map.fly(pin.at, CLOSE);
    },
    /** items: [{ apt, home }]. 목록과 같은 순서로 1번부터 번호를 붙인다. */
    async show(items) {
      const ticket = ++turn;
      pins = items.map(({ apt, home }, i) => ({
        id: apt.id, at: apt.at, top: `${i + 1}`, bottom: eok(home.p), on: true,
        label: `${i + 1}번 ${apt.name}, ${eok(home.p)}`, pick: () => onPick({ apt, home }),
      })).filter(pin => pin.at);
      box.hidden = !items.length;
      area.hidden = !pins.length;
      const lost = items.length - pins.length;
      note.textContent = lost ? `위치를 못 찾은 ${lost}곳은 목록에만 있어요.` : '';
      if (!pins.length) return;
      await open();
      if (ticket !== turn) return;
      if (!map) {
        area.hidden = true;
        note.textContent = '지도를 불러오지 못했어요. 목록은 그대로 볼 수 있어요.';
        return;
      }
      map.resize();
      // 같은 단지를 다시 그릴 때는 사용자가 옮겨 둔 화면을 그대로 둔다
      const ids = pins.map(pin => pin.id).sort().join();
      if (ids !== last) {
        clear();
        map.fit(pins.map(pin => pin.at));
      }
      last = ids;
      draw();
    },
  };
}
