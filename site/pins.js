// 고른 단지 몇 곳을 번호와 함께 지도에 보여 준다. 어떤 단지인지는 부르는 쪽이 정한다.
import { eok } from './homes.js';

const WIDTH = 50, HEIGHT = 44; // 핀이 이보다 가까우면 겹친다(px)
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

/** box가 화면에 보일 때 show를 부른다. onPick은 핀을 누르면 { apt, home }을 받는다. */
export function pinMap(box, { onPick }) {
  const area = document.createElement('div'), note = document.createElement('p');
  area.className = 'map';
  note.className = 'hint';
  box.replaceChildren(area, note);
  let opening = null, map = null, pins = [], last = '', turn = 0;

  const open = () => opening ??= import('./map.js')
    .then(({ createMap }) => createMap(area, { center: [126.99, 37.55], zoom: 8.5, inPage: true, onMove: draw }))
    .then(made => map = made)
    .catch(() => { opening = null; return null; });

  function draw() {
    map?.draw(cluster(pins, map.zoom()).map(group => group.length === 1 ? group[0] : {
      id: group.map(pin => pin.id).join(), at: group[0].at, top: group.map(pin => pin.top).join('·'), bottom: `${group.length}곳`, on: true,
      label: `${group.map(pin => pin.label).join(' / ')}. 누르면 확대해요`, pick: () => map.fit(group.map(pin => pin.at), 16),
    }));
  }

  return {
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
      if (ids !== last) map.fit(pins.map(pin => pin.at));
      last = ids;
      draw();
    },
  };
}
