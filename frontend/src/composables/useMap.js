// 지도 공통 진입점 — 서버 설정(GET /api/config/public 의 mapProvider)에 따라 TMAP 또는 카카오맵 래퍼로 넘긴다 (FR-01, EI-07).
//
// 화면·컴포넌트는 이 파일만 import 한다. 어느 지도를 쓸지와 키는 backend/application-local.yml 에서 정한다
// (tdy.api.map-provider, tmap-key, kakao-js-key). 프론트에는 키를 두지 않는다.
// 지도를 하나 더 붙이려면 useKakaoMap.js 와 같은 함수 묶음을 가진 파일을 만들고 아래 PROVIDERS 에 한 줄 추가한다.
import { ref } from 'vue'
import { API_BASE } from '@/api/http'
import * as tmap from './useTmap'
import * as kakao from './useKakaoMap'

const PROVIDERS = {
  tmap: { api: tmap, label: 'TMAP', keyName: 'tmap-key', keyLabel: 'TMAP 앱키', key: (c) => c.tmapAppKey, load: (k) => tmap.loadTmap(k) },
  kakao: {
    api: kakao, label: '카카오맵', keyName: 'kakao-js-key', keyLabel: '카카오 JavaScript 키', key: (c) => c.kakaoJsKey, load: (k) => kakao.loadKakao(k),
    // 카카오는 콘솔에 등록하지 않은 주소에서 부르면 지도 스크립트를 401(domain mismatched)로 막는다 — 가장 흔한 실패 원인
    failHint: `카카오 개발자 콘솔에 지금 접속 주소(${typeof location !== 'undefined' ? location.origin : ''})가 등록돼 있는지 확인해 주세요`,
  },
}

let impl = tmap // 지금 쓰는 래퍼. loadMap 이 서버 설정을 받아 고른다
const state = {
  promise: null,
  provider: ref('tmap'),
  hasKey: ref(false), // 서버에서 키를 받았는지 (안내 문구 분기용)
}

/** 서버 공개 설정. 서버가 꺼져 있으면 {} */
async function fetchConfig() {
  try {
    const res = await fetch(`${API_BASE}/config/public`)
    return res.ok ? await res.json() : {}
  } catch (e) {
    return {}
  }
}

/** 지도 SDK 로드 (앱에서 한 번만). 성공하면 SDK 객체, 키 없음/실패면 null (reject 하지 않음) */
export function loadMap() {
  if (state.promise) return state.promise
  state.promise = (async () => {
    const cfg = await fetchConfig()
    const name = PROVIDERS[cfg.mapProvider] ? cfg.mapProvider : 'tmap'
    const p = PROVIDERS[name]
    impl = p.api
    state.provider.value = name
    const key = p.key(cfg) || ''
    state.hasKey.value = !!key
    if (!key) {
      console.warn(`[지도] ${p.keyLabel}(${p.keyName})가 없어 지도를 띄우지 않습니다`)
      return null
    }
    return p.load(key)
  })()
  return state.promise
}

// 아래는 고른 래퍼로 그대로 넘긴다 (인자·반환값 설명은 useTmap.js / useKakaoMap.js)
export const createMap = (...a) => impl.createMap(...a)
export const latLng = (...a) => impl.latLng(...a)
export const setCenter = (...a) => impl.setCenter(...a)
/** 지도 SDK 내장 부드러운 이동. 래퍼에 없으면(TMAP) false — 부르는 쪽(TmapContainer.panTo)이 직접 움직인다 */
export const panTo = (...a) => (impl.panTo ? (impl.panTo(...a), true) : false)
export const getCenter = (...a) => impl.getCenter(...a)
export const getZoom = (...a) => impl.getZoom(...a)
export const getViewRadiusM = (...a) => impl.getViewRadiusM(...a)
export const createHtmlMarker = (...a) => impl.createHtmlMarker(...a)
export const createPolyline = (...a) => impl.createPolyline(...a)
export const remove = (...a) => impl.remove(...a)
export const on = (...a) => impl.on(...a)
export const fitBounds = (...a) => impl.fitBounds(...a)
export const resize = (...a) => impl.resize(...a)
export const destroy = (...a) => impl.destroy(...a)
export const screenProjector = (...a) => impl.screenProjector(...a)
export const mountCanvas = (...a) => impl.mountCanvas(...a)

/** 웹폰트 로드 여부 — 마커 폭 측정은 지도 종류와 상관없이 같은 코드를 쓴다 */
export const fontsReady = tmap.fontsReady

/** 지금 지도의 이름·키 이름 (안내 문구용) */
export function providerInfo() {
  return PROVIDERS[state.provider.value]
}

export function useMap() {
  return { loadMap, provider: state.provider, hasKey: state.hasKey, providerInfo }
}
