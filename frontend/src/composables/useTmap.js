// TMAP JS SDK v2 동적 로더 + 안전 래퍼 — 키가 없거나 로드 실패 시 null 을 돌려주고 절대 throw 하지 않는다 (FR-01, EI-07)
//
// 앱키는 프론트 .env 에 두지 않는다. 모든 키는 backend/application-local.yml 한 파일에서 관리하고,
// 프론트는 시작할 때 GET /api/config/public 으로 받아 온다 (useMap.js 가 받아서 loadTmap 에 넘긴다).
// 화면·컴포넌트는 이 파일을 직접 쓰지 않고 useMap.js 를 거친다 — 지도 종류(TMAP/카카오맵)는 거기서 고른다.
import { ref } from 'vue'

// 전역 1회 로드 상태 (여러 컴포넌트가 동시에 호출해도 스크립트는 한 번만 삽입)
const state = {
  promise: null,
  ready: ref(false),
  failed: ref(false),
  reason: ref(''),
  hasKey: ref(false), // 서버에서 키를 받았는지 (안내 문구 분기용)
}

/**
 * SDK 사용 가능 여부.
 * window.Tmapv2 객체만 있는 것으로는 부족하다 — jsv2 로더가 빈 Tmapv2 를 먼저 만들고
 * 실제 지도 코드(Map, LatLng 등)는 나중에 채우기 때문에, 생성자가 실제로 있는지까지 확인한다.
 * (확인하지 않으면 "T.LatLng is not a constructor" 오류가 난다)
 */
export function hasTmap() {
  const T = typeof window !== 'undefined' ? window.Tmapv2 : null
  return !!T && typeof T.Map === 'function' && typeof T.LatLng === 'function'
}

/** 스크립트 태그 하나를 붙이고 로드되면 resolve */
function appendScript(src) {
  return new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = src
    s.async = false // 순서 보장
    s.onload = resolve
    s.onerror = () => reject(new Error('SCRIPT_ERROR ' + src))
    document.head.appendChild(s)
  })
}

/**
 * TMAP jsv2 로더 실행.
 *
 * 문제: https://apis.openapi.sk.com/tmap/jsv2 는 "로더"일 뿐이고, 안에서 document.write('<script src=...>') 로
 *       실제 SDK 파일을 불러온다. 그런데 페이지 로드가 끝난 뒤 JS 로 붙인 스크립트에서는
 *       브라우저가 document.write 를 막는다 ("Failed to execute 'write' on 'Document'").
 * 해결: 로더가 실행되는 동안만 document.write 를 가로채서, 쓰려던 <script src="..."> 를
 *       정상적인 script 태그로 바꿔 붙인다. 로더 실행이 끝나면 원래 document.write 로 되돌린다.
 *       (앱키를 서버에서 받아 오기 때문에 index.html 에 고정 script 태그로 넣을 수 없어서 이 방식을 쓴다)
 */
async function runLoader(loaderUrl) {
  const originalWrite = document.write
  const pending = []
  document.write = (html) => {
    // html 안의 모든 <script src="..."> 를 찾아 순서대로 붙인다
    const re = /<script[^>]*src=["']([^"']+)["'][^>]*>/gi
    let m
    while ((m = re.exec(String(html))) !== null) pending.push(appendScript(m[1]))
  }
  try {
    await appendScript(loaderUrl) // 로더 실행 → 위의 가짜 document.write 가 호출됨
  } finally {
    document.write = originalWrite
  }
  await Promise.all(pending) // 실제 SDK 파일 로드 완료까지 대기
}

/** SDK 가 실제로 준비될 때까지 잠깐 기다린다 (최대 timeoutMs) */
function waitForTmap(timeoutMs) {
  return new Promise((resolve) => {
    const started = Date.now()
    const tick = () => {
      if (hasTmap()) return resolve(true)
      if (Date.now() - started > timeoutMs) return resolve(false)
      setTimeout(tick, 100)
    }
    tick()
  })
}

/**
 * SDK 로드. 성공하면 window.Tmapv2, 실패/키 없음이면 null (reject 하지 않음)
 * @param {string} appKey 서버(/config/public)에서 받은 TMAP 앱키
 */
export function loadTmap(appKey) {
  if (state.promise) return state.promise
  state.promise = (async () => {
    const fail = (reason) => {
      state.failed.value = true
      state.reason.value = reason
      console.warn('[TMAP] 지도 로드 실패:', reason)
      return null
    }

    if (hasTmap()) {
      state.ready.value = true
      return window.Tmapv2
    }

    state.hasKey.value = !!appKey
    if (!appKey) return fail('NO_KEY')

    try {
      await runLoader(`https://apis.openapi.sk.com/tmap/jsv2?version=1&appKey=${encodeURIComponent(appKey)}`)
    } catch (e) {
      return fail('SCRIPT_ERROR')
    }

    // 로드 후에도 SDK 가 내부 초기화를 마칠 시간이 조금 필요할 수 있다
    if (!(await waitForTmap(10000))) return fail('TIMEOUT')

    state.ready.value = true
    return window.Tmapv2
  })()
  return state.promise
}

/** Tmapv2 호출을 try/catch 로 감싼다. SDK 가 없거나 에러면 fallback 반환 */
export function safe(fn, fallback = null) {
  try {
    if (!hasTmap()) return fallback
    return fn(window.Tmapv2)
  } catch (e) {
    console.warn('[TMAP]', e)
    return fallback
  }
}

/** 지도 생성. 실패 시 null */
export function createMap(el, { lat, lng, zoom = 15 } = {}) {
  return safe(
    (T) =>
      new T.Map(el, {
        center: new T.LatLng(lat, lng),
        width: '100%',
        height: '100%',
        zoom,
        zoomControl: false,
        scrollwheel: true,
      }),
  )
}

export function latLng(lat, lng) {
  return safe((T) => new T.LatLng(lat, lng))
}

/** 지도 중심 이동 */
export function setCenter(map, lat, lng, zoom) {
  if (!map) return
  safe((T) => {
    map.setCenter(new T.LatLng(lat, lng))
    if (zoom) map.setZoom(zoom)
  })
}

/** 지도 중심 읽기 → { lat, lng } */
export function getCenter(map) {
  if (!map) return null
  return safe(() => {
    const c = map.getCenter()
    return { lat: c.lat(), lng: c.lng() }
  })
}

/** 현재 줌 레벨 (실패 시 15) */
export function getZoom(map) {
  if (!map) return 15
  return safe(() => map.getZoom(), 15) ?? 15
}

/**
 * 지금 화면에 보이는 범위를 "중심에서 모서리까지 거리(m)" 로 돌려준다.
 * 주변 정류장 조회 반경을 줌에 맞추는 데 쓴다. 실패하면 null.
 */
export function getViewRadiusM(map) {
  if (!map) return null
  return safe(() => {
    const b = map.getBounds()
    const ne = b.getNorthEast ? b.getNorthEast() : b._ne
    const sw = b.getSouthWest ? b.getSouthWest() : b._sw
    const lat1 = ne.lat ? ne.lat() : ne._lat, lng1 = ne.lng ? ne.lng() : ne._lng
    const lat2 = sw.lat ? sw.lat() : sw._lat, lng2 = sw.lng ? sw.lng() : sw._lng
    const dLat = Math.abs(lat1 - lat2) / 2, dLng = Math.abs(lng1 - lng2) / 2
    const midLat = (lat1 + lat2) / 2
    const my = dLat * 111320, mx = dLng * 111320 * Math.cos((midLat * Math.PI) / 180)
    return Math.round(Math.hypot(mx, my))
  })
}

/* ───────── HTML 마커 위치 맞추기 ─────────
 * TMAP 의 iconHTML 마커는 iconSize 를 주지 않으면 0×0 상자에 그려진다. 그 안에서 CSS translate(-50%) 를 쓰면
 * 가로는 0 의 절반 = 0 이라 아이콘이 "자기 너비의 절반만큼 오른쪽"으로 밀린다 (실측: 28px 아이콘 → 14px 오른쪽).
 * 그래서 HTML 을 화면 밖에서 한 번 그려 실제 크기를 재고, iconSize = 그 크기, offset = 좌표에 닿아야 할 점(기준점)을 넘긴다.
 * TMAP offset 의미(실측): "아이콘 상자 왼쪽 위에서 기준점까지의 거리" → 상자 왼쪽 위 = 화면점 − offset.
 *
 * 기준점 고르는 법 (위에서부터 우선)
 *   1) HTML 안에 data-anchor 속성이 있는 요소 → 그 요소의 정중앙 (예: 정류장 핀의 동그라미, 지하철역 네모, 내 위치 링)
 *   2) 바깥 div 가 .mk-anchor-bottom → 아래쪽 가운데
 *   3) 그 외 → 정중앙
 */
const fonts = typeof document !== 'undefined' ? document.fonts : null
/** 웹폰트(Noto Sans KR) 로드가 끝났는지 — 끝나면 라벨 폭이 바뀌므로 MapMarkers 가 이 값을 보고 마커를 다시 그린다 */
export const fontsReady = ref(!fonts || fonts.status === 'loaded')
if (fonts && !fontsReady.value) fonts.ready.then(() => { fontsReady.value = true }).catch(() => { fontsReady.value = true })

let measureHost = null
const measureCache = new Map()
/** 마커 HTML 의 실제 크기(w,h)와 기준점(ax,ay). 카카오맵 래퍼도 같은 값을 쓴다 */
export function measureHtml(html) {
  const hit = measureCache.get(html)
  if (hit) return hit
  if (!measureHost) {
    measureHost = document.createElement('div')
    measureHost.setAttribute('aria-hidden', 'true')
    measureHost.style.cssText = 'position:absolute;left:-10000px;top:-10000px;visibility:hidden;pointer-events:none;'
    document.body.appendChild(measureHost)
  }
  measureHost.innerHTML = `<div class="tm-mk">${html}</div>`
  const box = measureHost.firstElementChild
  const r = box.getBoundingClientRect()
  const w = Math.max(1, Math.ceil(r.width))
  const h = Math.max(1, Math.ceil(r.height))
  let ax = w / 2
  let ay = h / 2
  const a = box.querySelector('[data-anchor]')
  if (a) {
    const ar = a.getBoundingClientRect()
    ax = ar.left - r.left + ar.width / 2
    ay = ar.top - r.top + ar.height / 2
  } else if (box.querySelector('.mk-anchor-bottom')) {
    ay = h
  }
  measureHost.innerHTML = ''
  const out = { w, h, ax: Math.round(ax), ay: Math.round(ay) }
  if (fontsReady.value) {
    if (measureCache.size > 2000) measureCache.clear()
    measureCache.set(html, out) // 폰트 로드 전 측정값은 캐시하지 않는다 (로드 후 폭이 바뀜)
  }
  return out
}

/**
 * HTML 마커 생성 (iconHTML 사용). 반환된 marker 는 remove(marker) 로 제거.
 * 좌표에 닿는 점은 위 "기준점" 규칙으로 자동 계산한다. offsetX/offsetY(px) 를 주면 그만큼 아이콘을 더 옮긴다 (+ 는 오른쪽/아래).
 * @param {object} opts { lat, lng, html, offsetX, offsetY, onClick, title, zIndex }
 */
export function createHtmlMarker(map, { lat, lng, html, offsetX = 0, offsetY = 0, onClick, title, zIndex }) {
  if (!map) return null
  return safe((T) => {
    const m = measureHtml(html)
    const marker = new T.Marker({
      position: new T.LatLng(lat, lng),
      iconHTML: `<div class="tm-mk" style="width:${m.w}px;height:${m.h}px">${html}</div>`,
      iconSize: new T.Size(m.w, m.h),
      offset: new T.Point(m.ax - offsetX, m.ay - offsetY),
      map,
      title: title || '',
      ...(zIndex != null ? { zIndex } : {}),
    })
    if (onClick) marker.addListener('click', onClick)
    return marker
  })
}

/* ───────── 지도 좌표 → 화면 픽셀 (캔버스 레이어용) ─────────
 * TMAP 의 map.realToScreen 은 확대·축소 애니메이션 중에도 "지금 화면에 보이는" 위치를 돌려준다 (마커도 이 값으로 움직임).
 * 반면 getZoom() 은 애니메이션 도중에 최종 정수 줌으로 바로 바뀌어서, 줌·중심으로 직접 계산하면 애니메이션 동안 어긋난다.
 * 그래서 매 프레임 realToScreen 두 점으로 "메르카토르 → 화면" 1차 변환식을 만든다 (확대·이동만 있으므로 두 점이면 정확).
 * realToScreen 이 없으면 null → 호출하는 쪽이 예전 방식(줌·중심 계산)으로 그린다.
 */
const mercX = (lng) => (lng + 180) / 360
const mercY = (lat) => {
  const s = Math.sin((lat * Math.PI) / 180)
  return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)
}
/** 반환: { key, toPx(lat,lng) → [x,y], pxPerM(lat) } 또는 null. key 가 이전 프레임과 같으면 화면이 안 움직인 것 */
export function screenProjector(map) {
  if (!map || typeof map.realToScreen !== 'function') return null
  return safe((T) => {
    const c = map.getCenter()
    const lat0 = c.lat()
    const lng0 = c.lng()
    const d = 0.01
    const a = map.realToScreen(new T.LatLng(lat0, lng0))
    const b = map.realToScreen(new T.LatLng(lat0 + d, lng0 + d))
    const ax = Number(a?.x), ay = Number(a?.y), bx = Number(b?.x), by = Number(b?.y)
    const mx0 = mercX(lng0), my0 = mercY(lat0)
    const kx = (bx - ax) / (mercX(lng0 + d) - mx0)
    const ky = (by - ay) / (mercY(lat0 + d) - my0)
    if (![ax, ay, kx, ky].every(Number.isFinite) || kx === 0 || ky === 0) return null
    return {
      // 주의: 지도를 끌어서 옮기면 중심 좌표 자체가 바뀌므로 realToScreen(중심) 은 항상 화면 가운데다.
      //       그래서 화면 좌표만 비교하면 "안 움직였다"로 잘못 판단한다 → 중심 위경도까지 key 에 넣는다.
      key: `${lat0.toFixed(9)},${lng0.toFixed(9)},${ax.toFixed(2)},${ay.toFixed(2)},${bx.toFixed(2)},${by.toFixed(2)}`,
      toPx: (lat, lng) => [ax + (mercX(lng) - mx0) * kx, ay + (mercY(lat) - my0) * ky],
      pxPerM: (lat) => Math.abs(kx) / (40075016.686 * Math.cos((lat * Math.PI) / 180)),
    }
  })
}

/**
 * 폴리라인 생성 (points: [{lat,lng}]).
 * arrows=true 면 TMAP v2 Polyline 의 direction 옵션으로 선 안에 진행 방향 화살표(흰색)를 넣는다 — 노선 전체 형상(상행/하행) 표시용.
 * (direction/directionColor/directionOpacity 는 TMAP 웹 API v2 Polyline 옵션. 지원하지 않는 SDK 버전이면 무시되고 일반 선으로 그려진다)
 */
export function createPolyline(map, points, { color = '#4472B8', weight = 6, opacity = 0.6, dash = false, arrows = false } = {}) {
  if (!map || !points?.length) return null
  return safe(
    (T) =>
      new T.Polyline({
        path: points.map((p) => new T.LatLng(p.lat, p.lng)),
        strokeColor: color,
        strokeWeight: weight,
        strokeOpacity: opacity,
        strokeStyle: dash ? 'dash' : 'solid',
        ...(arrows ? { direction: true, directionColor: '#ffffff', directionOpacity: 0.95 } : {}),
        map,
      }),
  )
}

/** 다각형(이례상황 범위 버퍼·POLYGON) 생성. strokeWeight 0 이면 테두리 없음 */
export function createPolygon(map, points, { color = '#C8464E', fillOpacity = 0.25, strokeWeight = 2 } = {}) {
  if (!map || !points?.length) return null
  return safe(
    (T) =>
      new T.Polygon({
        paths: points.map((p) => new T.LatLng(p.lat, p.lng)),
        strokeColor: color,
        strokeWeight,
        strokeOpacity: strokeWeight ? 1 : 0,
        fillColor: color,
        fillOpacity,
        map,
      }),
  )
}

/** 원(이례상황 반경) 생성. strokeWeight 0 이면 테두리 없음 */
export function createCircle(map, { lat, lng, radius, color = '#C8464E', fillOpacity = 0.25, strokeWeight = 2 }) {
  if (!map) return null
  return safe(
    (T) =>
      new T.Circle({
        center: new T.LatLng(lat, lng),
        radius,
        strokeColor: color,
        strokeWeight,
        strokeOpacity: strokeWeight ? 1 : 0,
        fillColor: color,
        fillOpacity,
        map,
      }),
  )
}

/** 마커/폴리라인/원 공통 제거 */
export function remove(obj) {
  if (!obj) return
  // 선(Polyline)은 setMap(null) 만으로 지워지지 않는 경우가 있어 숨김 처리도 함께 한다
  try { obj.setVisible?.(false) } catch (e) { /* ignore */ }
  try {
    obj.setMap(null)
  } catch (e) { /* ignore */ }
}

/** 지도 이벤트 리스너 (예: 'dragend', 'zoom_changed') */
export function on(map, event, handler) {
  if (!map) return
  safe(() => map.addListener(event, handler))
}

/** 여러 좌표가 모두 보이도록 뷰 맞추기 */
export function fitBounds(map, points) {
  if (!map || !points?.length) return
  safe((T) => {
    const bounds = new T.LatLngBounds()
    points.forEach((p) => bounds.extend(new T.LatLng(p.lat, p.lng)))
    map.fitBounds(bounds)
  })
}

/** 지도 컨테이너 크기가 바뀌었을 때 타일을 다시 깐다 */
export function resize(map) {
  try { map?.resize?.() } catch (e) { /* ignore */ }
}

/** 지도 없애기 (화면을 떠날 때) */
export function destroy(map) {
  try { map?.destroy?.() } catch (e) { /* ignore */ }
}

/**
 * 이례상황 범위 캔버스를 지도 안에 넣는다 — TMAP 지도 루트(컨테이너의 첫 자식) 안, 타일 z1 · 선 z2 < 캔버스 z3 < 마커 z10.
 * 반환: { sync(), remove() }. sync 는 그리기 직전에 부른다 (TMAP 은 캔버스가 화면에 고정이라 할 일 없음).
 */
export function mountCanvas(map, container, canvas) {
  const host = container.firstElementChild || container
  if (canvas.parentNode !== host) host.appendChild(canvas)
  return {
    sync() {},
    remove() { if (canvas.parentNode) canvas.parentNode.removeChild(canvas) },
  }
}

export function useTmap() {
  return { loadTmap, hasTmap, ready: state.ready, failed: state.failed, reason: state.reason, hasKey: state.hasKey }
}
