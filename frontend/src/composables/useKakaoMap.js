// 카카오맵 JS SDK 동적 로더 + 안전 래퍼 — useTmap.js 와 같은 함수 묶음 (FR-01, EI-07).
// 키가 없거나 로드 실패 시 null 을 돌려주고 절대 throw 하지 않는다. 화면·컴포넌트는 useMap.js 를 거쳐 쓴다.
//
// TMAP 래퍼와 다른 점
//  - 확대 단계: 카카오는 level 1(가장 확대)~14 로 방향이 반대다. 앱은 TMAP 식 줌(클수록 확대)을 쓰므로 여기서 바꾼다 — zoomToLevel 참고
//  - HTML 마커: CustomOverlay + xAnchor/yAnchor (기준점을 내용 크기에 대한 비율로 준다)
//  - 좌표 → 화면: map.getProjection().containerPointFromCoords (카카오 지도는 웹 메르카토르가 아니라서 점마다 직접 묻는다)
//  - 선 안 방향 화살표(TMAP direction)가 없다 → 선 끝 화살표(endArrow)만 그린다
import { markRaw } from 'vue'
import { measureHtml } from './useTmap'

const state = { promise: null }

function K() {
  return typeof window !== 'undefined' && window.kakao && window.kakao.maps ? window.kakao.maps : null
}

/** SDK 사용 가능 여부 (kakao.maps.load 가 끝나 Map 생성자가 채워졌는지까지 확인) */
export function hasKakao() {
  const k = K()
  return !!k && typeof k.Map === 'function' && typeof k.LatLng === 'function'
}

/**
 * SDK 로드. 성공하면 kakao.maps, 실패/키 없음이면 null (reject 하지 않음).
 * autoload=false 로 스크립트만 받고 kakao.maps.load 로 초기화한다 (스크립트를 JS 로 붙일 때의 권장 방식).
 * @param {string} appKey 서버(/config/public)에서 받은 카카오 JavaScript 키. 콘솔에 접속 도메인이 등록돼 있어야 한다
 */
export function loadKakao(appKey) {
  if (state.promise) return state.promise
  state.promise = new Promise((resolve) => {
    const fail = (reason) => {
      console.warn('[카카오맵] 지도 로드 실패:', reason)
      resolve(null)
    }
    if (hasKakao()) return resolve(K())
    if (!appKey) return fail('NO_KEY')
    const s = document.createElement('script')
    s.src = `https://dapi.kakao.com/v2/maps/sdk.js?autoload=false&appkey=${encodeURIComponent(appKey)}`
    s.onerror = () => fail('SCRIPT_ERROR')
    s.onload = () => {
      try {
        window.kakao.maps.load(() => (hasKakao() ? resolve(K()) : fail('INIT_ERROR')))
      } catch (e) {
        fail('INIT_ERROR')
      }
    }
    document.head.appendChild(s)
    setTimeout(() => { if (!hasKakao()) fail('TIMEOUT') }, 10000) // 이미 resolve 됐으면 아무 일도 없다
  })
  return state.promise
}

/** kakao.maps 호출을 try/catch 로 감싼다. SDK 가 없거나 에러면 fallback 반환 */
export function safe(fn, fallback = null) {
  try {
    if (!hasKakao()) return fallback
    return fn(K())
  } catch (e) {
    console.warn('[카카오맵]', e)
    return fallback
  }
}

/*
 * 줌 ↔ 카카오 level.
 * 카카오 level L 의 해상도는 2^(L-3) m/px (level 3 = 1 m/px), TMAP 식 줌 z 는 서울 위도에서 약 124,190 / 2^z m/px.
 * 두 식을 같게 놓으면 z ≈ 19.9 − L 이라 "level = 20 − 줌" 으로 맞춘다 (줌 15 → level 5, 약 4 m/px). 계산으로 맞춘 근사값.
 */
function zoomToLevel(zoom) {
  return Math.min(14, Math.max(1, Math.round(20 - zoom)))
}

/**
 * 지도 생성. 실패 시 null.
 * markRaw: 화면들이 지도 객체를 ref 에 담는데, Vue 가 카카오 지도 객체를 반응형(Proxy)으로 감싸면 SDK 안쪽 목록까지 Proxy 가 되어
 * 이동·확대 때 "Cannot read properties of null" 오류가 나고 드래그가 끊긴다 → 반응형으로 만들지 않도록 표시한다.
 */
export function createMap(el, { lat, lng, zoom = 15 } = {}) {
  return safe((k) => {
    const map = markRaw(new k.Map(el, { center: new k.LatLng(lat, lng), level: zoomToLevel(zoom) }))
    installZoomFollow(k, map, el)
    return map
  })
}

/* 지도별 확대 애니메이션 상태 { animating, lastProjector } — screenProjector 가 애니메이션 동안 확대 전 변환값을 그대로 돌려주게 한다 */
const zoomState = new WeakMap()

/*
 * 확대·축소 애니메이션 동안 마커·이례상황 범위가 사라지지 않고 지도와 함께 움직이게 한다.
 *
 * 카카오맵은 확대·축소 애니메이션(약 0.3초) 동안 오버레이 층(CustomOverlay 가 들어 있는 div)을 display:none 으로 숨기고,
 * 끝나면 새 위치에 한꺼번에 다시 보여 준다. 그동안 타일과 선(svg)은 기준점을 중심으로 점점 커지거나 작아진다.
 * 여기서는 그 층을 숨기지 못하게 하고(.kk-follow, base.css), 선(svg)이나 타일이 지금 몇 배가 됐는지를 매 프레임 읽어
 * 오버레이 층에 같은 배율·같은 기준점의 transform 을 건다. 마커 하나하나는 반대로 줄여서(1/배율) 크기는 그대로 두고 위치만 따라가게 한다
 * (이례상황 범위 캔버스는 땅 위의 넓이라 지도와 같이 커지고 작아져야 하므로 그대로 둔다).
 *
 * SDK 가 공식으로 주는 기능이 아니라 화면 구조에 기대는 방식이다. 필요한 요소를 못 찾으면 아무것도 하지 않는다 (그때는 SDK 기본 동작: 잠깐 사라짐).
 */
function installZoomFollow(k, map, el) {
  const state = { animating: false, lastProjector: null }
  zoomState.set(map, state)
  let run = null

  const end = () => {
    if (!run) return
    const { pane, items, mo, baseTransform } = run
    run = null
    state.animating = false
    mo.disconnect()
    pane.classList.remove('kk-follow')
    pane.style.transform = baseTransform
    pane.style.transformOrigin = ''
    for (const it of items) {
      it.w.style.transform = ''
      it.w.style.transformOrigin = ''
    }
  }

  const begin = () => {
    if (run) { // 휠을 연달아 굴려 확대가 이어지는 경우: 처음 잡은 기준을 그대로 쓰고 제한 시간만 늘린다
      run.deadline = performance.now() + 1500
      return
    }
    const first = el.querySelector('.tm-mk, canvas[aria-hidden]')
    const pane = first && first.parentNode && first.parentNode.parentNode // 오버레이 층
    // 배율을 읽을 기준: 선이 그려지는 svg (있으면), 없으면 타일 이미지 하나
    const ref = el.querySelector('svg') || Array.from(el.querySelectorAll('img')).find((i) => i.src.includes('/tile/'))
    if (!pane || !ref || !el.contains(pane) || pane === el) return
    const r0 = ref.getBoundingClientRect()
    if (!r0.width) return
    const origin = pane.parentNode.getBoundingClientRect() // 오버레이 층의 원점 (층이 숨겨지면 자기 크기를 못 재므로 부모로)
    // 마커(크기 유지 대상)와 각자의 기준점. 카카오맵은 기준점을 음수 margin 으로 표현한다: margin -43px 0 0 -40px → 기준점 (40, 43)
    const items = Array.from(pane.children)
      .filter((w) => !w.querySelector('canvas'))
      .map((w) => ({ w, ox: -(parseFloat(w.style.marginLeft) || 0), oy: -(parseFloat(w.style.marginTop) || 0) }))
    const mo = new MutationObserver(() => {
      if (!run) return
      if (pane.style.display === 'none') run.seenHidden = true
      else if (run.seenHidden) end() // 카카오맵이 층을 다시 보여 줬다 = 애니메이션 끝, 마커가 새 위치로 옮겨졌다
    })
    run = { pane, items, mo, baseTransform: pane.style.transform, deadline: performance.now() + 1500, seenHidden: pane.style.display === 'none' }
    state.animating = true
    pane.classList.add('kk-follow')
    mo.observe(pane, { attributes: true, attributeFilter: ['style'] })

    const tick = () => {
      if (!run) return
      if (performance.now() > run.deadline || !document.contains(ref)) return end()
      const r = ref.getBoundingClientRect()
      const s = r.width / r0.width // 지금 배율 (확대 1 → 2, 축소 1 → 0.5)
      if (Number.isFinite(s) && s > 0 && Math.abs(1 - s) > 0.004) {
        // 기준점(커서 위치 등): 화면에서 움직이지 않는 점. left(t) = a + (left0 − a)·s 를 a 에 대해 푼 것
        const ax = (r.left - r0.left * s) / (1 - s) - origin.left
        const ay = (r.top - r0.top * s) / (1 - s) - origin.top
        pane.style.transformOrigin = `${ax}px ${ay}px`
        pane.style.transform = `scale(${s})`
        const inv = 1 / s
        for (const it of items) {
          it.w.style.transformOrigin = `${it.ox}px ${it.oy}px`
          it.w.style.transform = `scale(${inv})`
        }
      }
      requestAnimationFrame(tick)
    }
    tick()
  }

  k.event.addListener(map, 'zoom_start', begin)
}

export function latLng(lat, lng) {
  return safe((k) => new k.LatLng(lat, lng))
}

/** 지도 중심 이동 */
export function setCenter(map, lat, lng, zoom) {
  if (!map) return
  safe((k) => {
    if (zoom) map.setLevel(zoomToLevel(zoom))
    map.setCenter(new k.LatLng(lat, lng))
  })
}

/** 지금 줌 그대로 중심을 부드럽게 옮긴다 (카카오맵 내장 애니메이션). 이동 거리가 화면보다 크면 카카오맵이 애니메이션 없이 바로 옮긴다 */
export function panTo(map, lat, lng) {
  if (!map) return
  safe((k) => map.panTo(new k.LatLng(lat, lng)))
}

/** 지도 중심 읽기 → { lat, lng } */
export function getCenter(map) {
  if (!map) return null
  return safe(() => {
    const c = map.getCenter()
    return { lat: c.getLat(), lng: c.getLng() }
  })
}

/** 현재 줌 (TMAP 식 숫자로 바꿔서. 실패 시 15) */
export function getZoom(map) {
  if (!map) return 15
  return safe(() => 20 - map.getLevel(), 15) ?? 15
}

/** 지금 화면에 보이는 범위를 "중심에서 모서리까지 거리(m)" 로. 실패하면 null */
export function getViewRadiusM(map) {
  if (!map) return null
  return safe(() => {
    const b = map.getBounds()
    const ne = b.getNorthEast(), sw = b.getSouthWest()
    const dLat = Math.abs(ne.getLat() - sw.getLat()) / 2, dLng = Math.abs(ne.getLng() - sw.getLng()) / 2
    const midLat = (ne.getLat() + sw.getLat()) / 2
    const my = dLat * 111320, mx = dLng * 111320 * Math.cos((midLat * Math.PI) / 180)
    return Math.round(Math.hypot(mx, my))
  })
}

/**
 * HTML 마커 생성 (CustomOverlay). 반환값은 remove(marker) 로 제거, setPosition(latLng(..)) 으로 이동.
 * 좌표에 닿는 점(기준점)은 TMAP 래퍼와 같은 규칙(measureHtml: data-anchor → .mk-anchor-bottom → 정중앙)으로 구해 비율로 넘긴다.
 * @param {object} opts { lat, lng, html, offsetX, offsetY, onClick, title, zIndex }
 */
export function createHtmlMarker(map, { lat, lng, html, offsetX = 0, offsetY = 0, onClick, title, zIndex }) {
  if (!map) return null
  return safe((k) => {
    const m = measureHtml(html)
    const el = document.createElement('div')
    el.className = 'tm-mk'
    el.style.width = m.w + 'px'
    el.style.height = m.h + 'px'
    el.innerHTML = html
    if (title) el.title = title
    if (onClick) el.addEventListener('click', onClick)
    return new k.CustomOverlay({
      map,
      position: new k.LatLng(lat, lng),
      content: el,
      xAnchor: (m.ax - offsetX) / m.w,
      yAnchor: (m.ay - offsetY) / m.h,
      zIndex: zIndex != null ? zIndex : 10, // 이례상황 범위 캔버스(1)보다 위
      // clickable 은 켜지 않는다 — 켜면 마커·이름표 위에서 시작한 드래그·휠 확대가 지도에 전달되지 않아,
      // 정류장이 빽빽한 곳에서는 지도를 끌 수 없다. (마커 클릭은 MapMarkers 가 지도 DOM 의 click 을 위임받아 처리)
    })
  })
}

/**
 * 지도 좌표 → 화면 픽셀 (이례상황 캔버스 레이어용).
 * 반환: { key, toPx(lat,lng) → [x,y], pxPerM(lat) } 또는 null. key 가 이전 프레임과 같으면 화면이 안 움직인 것.
 */
export function screenProjector(map) {
  if (!map) return null
  // 확대·축소 애니메이션 동안에는 확대 전 변환값을 그대로 돌려준다 — 캔버스가 오버레이 층과 함께 커지고 작아지는 중이라,
  // 여기서 새 배율로 다시 그리면 두 번 확대된다. (key 가 같으므로 IncidentLayer 는 다시 그리지 않는다)
  const zs = zoomState.get(map)
  if (zs && zs.animating && zs.lastProjector) return zs.lastProjector
  const pr = computeProjector(map)
  if (zs && pr) zs.lastProjector = pr
  return pr
}

function computeProjector(map) {
  return safe((k) => {
    const proj = map.getProjection()
    const c = map.getCenter()
    const lat0 = c.getLat(), lng0 = c.getLng()
    const d = 0.01
    const a = proj.containerPointFromCoords(new k.LatLng(lat0, lng0))
    const b = proj.containerPointFromCoords(new k.LatLng(lat0 + d, lng0))
    const perM = Math.hypot(b.x - a.x, b.y - a.y) / (d * 111320) // 위도 0.01° ≈ 1,113 m 가 화면에서 몇 px 인지
    if (!Number.isFinite(perM) || perM <= 0) return null
    return {
      key: `${map.getLevel()},${lat0.toFixed(9)},${lng0.toFixed(9)},${a.x.toFixed(2)},${a.y.toFixed(2)},${b.y.toFixed(2)}`,
      toPx: (lat, lng) => {
        const p = proj.containerPointFromCoords(new k.LatLng(lat, lng))
        return [p.x, p.y]
      },
      pxPerM: () => perM,
    }
  })
}

/**
 * 폴리라인 생성 (points: [{lat,lng}]).
 * arrows=true 면 선 끝에만 화살표를 붙인다 (카카오맵에는 TMAP 처럼 선 안에 방향 화살표를 반복해 넣는 옵션이 없다).
 */
export function createPolyline(map, points, { color = '#4472B8', weight = 6, opacity = 0.6, dash = false, arrows = false } = {}) {
  if (!map || !points?.length) return null
  return safe(
    (k) =>
      new k.Polyline({
        map,
        path: points.map((p) => new k.LatLng(p.lat, p.lng)),
        strokeColor: color,
        strokeWeight: weight,
        strokeOpacity: opacity,
        strokeStyle: dash ? 'shortdash' : 'solid',
        endArrow: !!arrows,
      }),
  )
}

/** 마커/폴리라인 공통 제거 */
export function remove(obj) {
  if (!obj) return
  try { obj.setMap(null) } catch (e) { /* ignore */ }
}

/**
 * 지도 이벤트 리스너 ('dragend', 'zoom_changed', 'click').
 * click 은 TMAP 과 같은 모양 { latLng: { lat, lng } } 으로 바꿔서 넘긴다.
 */
export function on(map, event, handler) {
  if (!map) return
  safe((k) =>
    k.event.addListener(map, event, (e) => {
      const ll = e && e.latLng
      handler(ll ? { latLng: { lat: ll.getLat(), lng: ll.getLng() } } : e)
    }),
  )
}

/** 여러 좌표가 모두 보이도록 뷰 맞추기 */
export function fitBounds(map, points) {
  if (!map || !points?.length) return
  safe((k) => {
    const bounds = new k.LatLngBounds()
    points.forEach((p) => bounds.extend(new k.LatLng(p.lat, p.lng)))
    map.setBounds(bounds)
  })
}

/**
 * 지도 컨테이너 크기가 바뀌었을 때 타일을 다시 깐다.
 * 카카오맵의 relayout 은 왼쪽 위를 기준으로 다시 맞추기 때문에 그냥 부르면 보던 곳이 옆으로 밀린다
 * (패널을 접거나 창 크기를 바꿀 때) → 보던 중심을 기억했다가 다시 맞춘다.
 */
export function resize(map) {
  if (!map) return
  safe(() => {
    const center = map.getCenter()
    map.relayout()
    map.setCenter(center)
  })
}

/** 지도 없애기 — 카카오맵은 따로 없애는 함수가 없다 (컨테이너 DOM 이 사라지면 같이 정리된다) */
export function destroy() {}

/**
 * 이례상황 범위 캔버스를 지도 안에 넣는다 — 마커와 같은 층(CustomOverlay)에 zIndex 1 로 올려 선 위·마커(10~) 아래에 오게 한다.
 * 오버레이는 지도와 함께 움직이므로, 그리기 직전에 sync() 로 화면에 다시 맞춘다:
 * 오버레이는 지도 중심에 두고 캔버스를 그만큼 왼쪽 위로 당겨 화면 전체를 덮게 한다.
 * (화면 모서리 좌표에 두면 카카오맵이 "화면 밖 오버레이"로 보고 DOM 에서 떼어 버려 아무것도 안 보인다)
 * 반환: { sync(), remove() }
 */
export function mountCanvas(map, container, canvas) {
  const noop = { sync() {}, remove() { if (canvas.parentNode) canvas.parentNode.removeChild(canvas) } }
  if (!map) return noop
  return (
    safe((k) => {
      const overlay = new k.CustomOverlay({ map, position: map.getCenter(), content: canvas, xAnchor: 0, yAnchor: 0, zIndex: 1 })
      return {
        sync() {
          safe(() => {
            const center = map.getCenter()
            const p = map.getProjection().containerPointFromCoords(center) // 중심의 화면 좌표 (거의 화면 한가운데)
            overlay.setPosition(center)
            canvas.style.left = -p.x + 'px'
            canvas.style.top = -p.y + 'px'
          })
        },
        remove() {
          try { overlay.setMap(null) } catch (e) { /* ignore */ }
        },
      }
    }) || noop
  )
}
