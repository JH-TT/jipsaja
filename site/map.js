// 지도 그리기만 맡는다. 무엇을 보여 줄지는 homes.js가 정한다.
import * as maplibregl from './vendor/maplibre-gl.mjs';

const dark = matchMedia('(prefers-color-scheme: dark)');
const NAME = ['coalesce', ['get', 'name:ko'], ['get', 'name:nonlatin'], ['get', 'name']];

/** 영어와 한국어가 겹쳐 나오는 기본 지도를 한국어 이름만 나오게 바꾼다. */
async function style() {
  const res = await fetch(`https://tiles.openfreemap.org/styles/${dark.matches ? 'dark' : 'positron'}`);
  if (!res.ok) throw new Error(`지도 ${res.status}`);
  const json = await res.json();
  for (const layer of json.layers) {
    const text = layer.layout?.['text-field'];
    if (text && JSON.stringify(text).includes('name')) layer.layout['text-field'] = NAME;
  }
  return json;
}

export async function createMap(container, { center, zoom, onMove }) {
  const map = new maplibregl.Map({
    container, center, zoom, style: await style(),
    minZoom: 7.5, maxZoom: 18, maxBounds: [[125, 36], [128.8, 39]],
    dragRotate: false, pitchWithRotate: false, touchPitch: false,
    attributionControl: { compact: true },
    locale: { 'GeolocateControl.FindMyLocation': '내 위치', 'GeolocateControl.LocationNotAvailable': '위치를 알 수 없음',
      'NavigationControl.ZoomIn': '확대', 'NavigationControl.ZoomOut': '축소', 'AttributionControl.ToggleAttribution': '지도 출처' },
  });
  map.touchZoomRotate.disableRotation();
  map.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-right');
  map.addControl(new maplibregl.GeolocateControl({ fitBoundsOptions: { maxZoom: 14.5 } }), 'top-right');
  map.on('moveend', onMove);
  dark.addEventListener('change', async () => map.setStyle(await style()));

  let markers = new Map();
  return {
    zoom: () => map.getZoom(),
    bounds: () => map.getBounds(),
    center: () => map.getCenter(),
    resize: () => map.resize(),
    fly: (at, z) => map.flyTo({ center: [at[1], at[0]], zoom: z, duration: 500 }),
    /** pins: {id, at: [위도, 경도], top, bottom, on, label, pick}. 앞에 있는 것일수록 위에 그린다. */
    draw(pins) {
      const next = new Map();
      pins.forEach((pin, i) => {
        let marker = markers.get(pin.id);
        if (!marker) {
          const el = document.createElement('button');
          el.type = 'button';
          el.append(document.createElement('b'), document.createElement('span'));
          marker = new maplibregl.Marker({ element: el, anchor: 'bottom' }).setLngLat([pin.at[1], pin.at[0]]).addTo(map);
        }
        markers.delete(pin.id);
        next.set(pin.id, marker);
        const el = marker.getElement();
        el.classList.add('pin');
        el.classList.toggle('on', pin.on);
        el.firstChild.textContent = pin.top;
        el.lastChild.textContent = pin.bottom;
        el.setAttribute('aria-label', pin.label);
        el.style.zIndex = pins.length - i;
        el.onclick = pin.pick;
      });
      for (const old of markers.values()) old.remove();
      markers = next;
    },
  };
}
