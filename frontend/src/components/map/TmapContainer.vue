<!-- 지도 컨테이너 — useMap 으로 SDK 로드(TMAP 또는 카카오맵, 서버 설정 mapProvider), ready/moveend emit, map·el expose. 키가 없으면 안내 패널 (FR-01, EI-07) -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useMap, createMap, setCenter as tmSetCenter, panTo as tmPanTo, getCenter as tmGetCenter, fitBounds as tmFitBounds, on as tmOn, getZoom, getViewRadiusM, resize, destroy } from '@/composables/useMap'
import { distanceM } from '@/utils/geo'

const props = defineProps({
  center: { type: Object, default: () => ({ lat: 37.5665, lng: 126.978 }) },
  zoom: { type: Number, default: 15 },
  interactive: { type: Boolean, default: true },
})
const emit = defineEmits(['ready', 'moveend', 'click', 'fail'])

const el = ref(null)
let ro = null // ResizeObserver
const map = ref(null)
const status = ref('loading') // loading | ready | nokey | failed
const { loadMap, hasKey, provider, providerInfo } = useMap()
const info = computed(() => providerInfo()) // 지금 지도의 이름·키 이름 (안내 문구·좌상단 표시)

let moveTimer = null
function emitMove() {
  // 드래그·줌이 연달아 오므로 150ms 모아서 한 번만
  clearTimeout(moveTimer)
  moveTimer = setTimeout(() => {
    const c = tmGetCenter(map.value)
    // 중심 + 줌 + 화면 반경(m) 을 함께 알려 준다 (확대/축소에 맞춰 정류장 조회 범위를 바꾸기 위해)
    if (c) emit('moveend', { ...c, zoom: getZoom(map.value), viewRadius: getViewRadiusM(map.value) })
  }, 150)
}

onMounted(async () => {
  const T = await loadMap()
  if (!T || !el.value) {
    status.value = hasKey.value ? 'failed' : 'nokey'
    emit('fail', status.value)
    return
  }
  map.value = createMap(el.value, { lat: props.center.lat, lng: props.center.lng, zoom: props.zoom })
  if (!map.value) {
    status.value = 'failed'
    emit('fail', 'failed')
    return
  }
  status.value = 'ready'
  // PC 레이아웃: 패널이 접히거나 창 크기가 바뀌면 지도 컨테이너 폭이 변한다 → 지도에 알려 타일을 다시 깐다
  try {
    ro = new ResizeObserver(() => resize(map.value))
    ro.observe(el.value)
  } catch (e) { /* ResizeObserver 없음 */ }
  tmOn(map.value, 'dragend', emitMove)
  tmOn(map.value, 'zoom_changed', emitMove)
  // 지도 빈 곳 클릭 → 좌표 emit (장소 핀 찍기 등). TMAP v2 는 e.latLng 로 좌표를 준다 (카카오맵 래퍼도 같은 모양으로 넘긴다)
  tmOn(map.value, 'click', (e) => {
    try {
      const ll = e?.latLng || e?._data?.lngLat
      const lat = typeof ll?.lat === 'function' ? ll.lat() : ll?.lat
      const lng = typeof ll?.lng === 'function' ? ll.lng() : ll?.lng
      if (lat != null && lng != null) emit('click', { lat: Number(lat), lng: Number(lng) })
    } catch (err) { /* ignore */ }
  })
  el.value.addEventListener('pointerdown', cancelPan, true) // 부드러운 이동(panTo) 중에 사용자가 지도를 잡으면 멈춘다
  emit('ready', map.value)
  if (provider.value === 'tmap') attachDragRelease() // 아래 드래그 보정은 TMAP 에서만 필요
})

/*
 * 드래그가 마우스를 뗀 뒤에도 이어지는 현상 대응.
 * TMAP 은 지도 DOM 안의 mousedown 으로 드래그를 시작하고 mouseup 으로 끝내는데, 손을 뗀 자리가 지도 밖(시트·플로팅 버튼·창 밖)이거나
 * 마커 위면 mouseup 이 지도에 전달되지 않아 "계속 드래그 중" 상태로 남는다. 그래서 window 에서 mouseup/터치 끝을 받아
 * 지도 DOM 안에서 mouseup 이 난 것처럼 합성 이벤트를 한 번 더 보낸다 (이미 지도 안에서 난 mouseup 은 건드리지 않는다).
 */
let dragging = false
function onDown(e) { if (e.button === 0 || e.button === undefined) dragging = true }
/** 지도 DOM 안에서 mouseup 이 난 것처럼 합성 이벤트를 보낸다. 커서 아래 요소(마커 위여도)에서 올려 보내 TMAP 리스너까지 닿게 한다 */
function releaseDrag(x, y) {
  dragging = false
  let target = null
  try { target = document.elementFromPoint(x, y) } catch (err) { /* ignore */ }
  if (!target || !el.value?.contains(target)) target = el.value?.firstElementChild || el.value
  try {
    target?.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, clientX: x, clientY: y, button: 0 }))
  } catch (err) { /* ignore */ }
}
function onUpAnywhere(e) {
  if (!dragging) return
  if (el.value && e.target && el.value.contains(e.target)) { dragging = false; return }
  const t = e.changedTouches ? e.changedTouches[0] : e
  releaseDrag(t?.clientX ?? 0, t?.clientY ?? 0)
}
/*
 * 손을 뗐는데도 지도가 끌려오는 경우의 안전망: 드래그 중으로 알고 있는데 마우스 버튼이 하나도 안 눌려 있으면(e.buttons === 0)
 * 이미 놓은 것이므로 바로 끝낸다. 창 밖에서 놓았거나, 마커·패널 위에서 놓아 mouseup 이 지도에 안 간 경우 모두 여기서 잡힌다.
 */
function onMoveAnywhere(e) {
  if (dragging && e.buttons === 0) releaseDrag(e.clientX, e.clientY)
}
function onBlur() { dragging = false }
function attachDragRelease() {
  if (!el.value) return
  el.value.addEventListener('mousedown', onDown)
  el.value.addEventListener('touchstart', onDown, { passive: true })
  window.addEventListener('mouseup', onUpAnywhere, true)
  window.addEventListener('touchend', onUpAnywhere, true)
  window.addEventListener('mousemove', onMoveAnywhere, true)
  window.addEventListener('blur', onBlur)
}

onBeforeUnmount(() => {
  try { ro?.disconnect() } catch (e) { /* ignore */ }
  window.removeEventListener('mouseup', onUpAnywhere, true)
  window.removeEventListener('touchend', onUpAnywhere, true)
  window.removeEventListener('mousemove', onMoveAnywhere, true)
  window.removeEventListener('blur', onBlur)
  clearTimeout(moveTimer)
  cancelPan()
  destroy(map.value)
  map.value = null
})

// 부모가 center 를 바꾸면 지도도 이동
watch(
  () => props.center,
  (c) => {
    if (c && map.value) tmSetCenter(map.value, c.lat, c.lng)
  },
  { deep: true },
)

function setCenter(lat, lng, zoom) {
  tmSetCenter(map.value, lat, lng, zoom)
}
/**
 * 지금 줌 그대로 중심만 부드럽게 옮긴다 (사람이 지도를 끌어 옮기듯 — 빠르게 출발해 천천히 멈춤).
 * 가까운 거리는 지도 SDK 내장 이동(카카오맵 panTo)을 쓰고, SDK 에 없거나(TMAP) 먼 거리면 매 프레임 setCenter 로 직접 움직인다.
 * 이동 중에 사용자가 지도를 누르면 멈춘다. "동작 줄이기" 설정이면 바로 이동.
 */
const PAN_MS = 450 // 추정: 신속하면서 이동 방향이 보이는 정도
let panRaf = 0
function cancelPan() {
  if (panRaf) cancelAnimationFrame(panRaf)
  panRaf = 0
}
function panTo(lat, lng) {
  cancelPan()
  const from = tmGetCenter(map.value)
  if (!from || window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return tmSetCenter(map.value, lat, lng)
  // 화면 안쪽 거리면 SDK 내장 이동(타일 층을 통째로 밀어 가장 매끄럽다)을 쓴다. 멀면 SDK 가 애니메이션 없이 건너뛰므로 아래에서 직접 움직인다.
  // 기준(화면 중심~모서리 거리)은 추정 — 카카오맵 문서는 "이동 거리가 화면보다 크면" 이라고만 한다
  const viewR = getViewRadiusM(map.value)
  if (viewR && distanceM(from, { lat, lng }) < viewR && tmPanTo(map.value, lat, lng)) return
  const t0 = performance.now()
  const step = (now) => {
    const t = Math.min(1, (now - t0) / PAN_MS)
    const e = 1 - Math.pow(1 - t, 3) // ease-out
    tmSetCenter(map.value, from.lat + (lat - from.lat) * e, from.lng + (lng - from.lng) * e)
    panRaf = t < 1 ? requestAnimationFrame(step) : 0
  }
  panRaf = requestAnimationFrame(step)
}
function getCenter() {
  return tmGetCenter(map.value) || { ...props.center }
}
function fitBounds(points) {
  tmFitBounds(map.value, points)
}

defineExpose({ map, el, status, setCenter, panTo, getCenter, fitBounds })
</script>

<template>
  <div class="tmap-wrap tmap-root">
    <div ref="el" class="tmap-el"></div>
    <!-- 키 없음/실패: 프로토타입의 가짜 지도처럼 surf2 배경 + 안내. 시트·카드는 그대로 동작한다 -->
    <div v-if="status === 'nokey' || status === 'failed'" class="tmap-fallback">
      <div class="fallback-grid"></div>
      <div class="fallback-note">
        <b>{{ status === 'nokey' ? `${info.keyLabel}를 설정하면 지도가 표시됩니다` : '지도를 불러오지 못했어요' }}</b>
        <span>{{ status === 'nokey' ? `backend/application-local.yml 의 ${info.keyName} 를 채우고 백엔드를 다시 켜 주세요` : info.failHint || '네트워크 상태를 확인한 뒤 다시 열어 주세요' }}</span>
      </div>
    </div>
    <slot />
  </div>
</template>

<style scoped>
/* isolation: 지도 SDK 안쪽의 z-index(카카오맵 마커는 150 까지)가 바깥으로 새어 나와 범례·버튼·시트를 덮지 않게 지도를 한 층으로 묶는다 */
.tmap-wrap { position: absolute; inset: 0; background: var(--surf2); overflow: hidden; isolation: isolate; }
.tmap-el { position: absolute; inset: 0; }
.tmap-fallback { position: absolute; inset: 0; background: var(--surf2); display: flex; align-items: center; justify-content: center; }
.fallback-grid { position: absolute; inset: 0; background-image: linear-gradient(rgba(255,255,255,.3) 1px, transparent 1px), linear-gradient(90deg, rgba(255,255,255,.3) 1px, transparent 1px); background-size: 80px 80px; }
.fallback-note { position: relative; margin: 0 32px; padding: 14px 16px; border-radius: 14px; background: rgba(255,255,255,.85); color: var(--sub); font-size: 12px; line-height: 1.5; display: flex; flex-direction: column; gap: 4px; text-align: center; }
.fallback-note b { color: var(--navy); font-size: 13px; }
</style>
