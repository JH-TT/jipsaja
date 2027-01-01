// 지도 그리기만 맡는다. 무엇을 보여 줄지는 homes.js와 pins.js가 정한다.
import * as maplibregl from './vendor/maplibre-gl.mjs';

const dark = matchMedia('(prefers-color-scheme: dark)');
const NAME = ['coalesce', ['get', 'name:ko'], ['get', 'name:nonlatin'], ['get', 'name']];

/** 지하철역. 집값 핀보다 아래에 깔리도록 지도 그림의 일부로 넣는다. */
function addStations(json) {
  const [ink, paper] = dark.matches ? ['#e6e8eb', '#16181c'] : ['#16181c', '#ffffff'];
  json.sources.stations = { type: 'geojson', data: new URL('data/stations.geojson', document.baseURI).href };
  json.layers.push({
    id: 'station-dot', type: 'circle', source: 'stations', minzoom: 10.5,
    paint: { 'circle-radius': ['interpolate', ['linear'], ['zoom'], 10.5, 2, 14, 5], 'circle-color': paper,
      'circle-stroke-color': ink, 'circle-stroke-width': ['interpolate', ['linear'], ['zoom'], 10.5, 1, 14, 2] },
  }, {
    id: 'station-name', type: 'symbol', source: 'stations', minzoom: 12,
    layout: { 'text-field': ['get', 'name'], 'text-font': ['Noto Sans Bold'], 'text-size': 13,
      'text-variable-anchor': ['top', 'right', 'left'], 'text-radial-offset': 0.7 },
    paint: { 'text-color': ink, 'text-halo-color': paper, 'text-halo-width': 1.5 },
  });
}

/** 영어와 한국어가 겹쳐 나오는 기본 지도를 한국어 이름만 나오게 바꾼다. */
async function style() {
  const res = await fetch(`https://tiles.openfreemap.org/styles/${dark.matches ? 'dark' : 'positron'}`);
  if (!res.ok) throw new Error(`지도 ${res.status}`);
  const json = await res.json();
  for (const layer of json.layers) {
    const text = layer.layout?.['text-field'];
    if (text && JSON.stringify(text).includes('name')) layer.layout['text-field'] = NAME;
  }
  addStations(json);
  return json;
}

/** inPage: 글 사이에 놓인 지도. 한 손가락은 화면을 넘기고 두 손가락으로 지도를 움직인다. */
export async function createMap(container, { center, zoom, onMove, inPage = false }) {
  const map = new maplibregl.Map({
    container, center, zoom, style: await style(),
    minZoom: 7.5, maxZoom: 18, maxBounds: [[125, 36], [128.8, 39]],
    dragRotate: false, pitchWithRotate: false, touchPitch: false,
    attributionControl: { compact: true }, cooperativeGestures: inPage,
    locale: { 'GeolocateControl.FindMyLocation': '내 위치', 'GeolocateControl.LocationNotAvailable': '위치를 알 수 없음',
      'NavigationControl.ZoomIn': '확대', 'NavigationControl.ZoomOut': '축소', 'AttributionControl.ToggleAttribution': '지도 출처',
      'CooperativeGesturesHandler.MobileHelpText': '두 손가락으로 지도를 움직이세요',
      'CooperativeGesturesHandler.WindowsHelpText': 'Ctrl을 누른 채 스크롤하면 확대돼요',
      'CooperativeGesturesHandler.MacHelpText': '⌘를 누른 채 스크롤하면 확대돼요' },
  });
  map.touchZoomRotate.disableRotation();
  map.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'top-right');
  if (!inPage) map.addControl(new maplibregl.GeolocateControl({ fitBoundsOptions: { maxZoom: 14.5 } }), 'top-right');
  if (onMove) map.on('moveend', onMove);
  dark.addEventListener('change', async () => map.setStyle(await style()));

  let markers = new Map();
  return {
    zoom: () => map.getZoom(),
    bounds: () => map.getBounds(),
    center: () => map.getCenter(),
    resize: () => map.resize(),
    fly: (at, z) => map.flyTo({ center: [at[1], at[0]], zoom: z, duration: 500 }),
    /** 모든 위치가 보이게 맞춘다. 핀은 위치에서 위로 그려져 위쪽 여백을 더 둔다. */
    fit(places, maxZoom = 14) {
      const bounds = new maplibregl.LngLatBounds();
      for (const [lat, lng] of places) bounds.extend([lng, lat]);
      map.fitBounds(bounds, { padding: { top: 56, bottom: 28, left: 36, right: 52 }, maxZoom, duration: 0 });
    },
    /** pins: {id, at: [위도, 경도], top, bottom, on, chosen, label, pick}. 앞에 있는 것일수록 위에 그린다. */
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
        el.classList.toggle('chosen', !!pin.chosen);
        el.firstChild.textContent = pin.top;
        el.lastChild.textContent = pin.bottom;
        el.setAttribute('aria-label', pin.label);
        el.style.zIndex = pin.chosen ? pins.length + 1 : pins.length - i;
        el.onclick = pin.pick;
      });
      for (const old of markers.values()) old.remove();
      markers = next;
    },
  };
}
