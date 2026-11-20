<!-- PC 웹 왼쪽 패널 — 길찾기 (네이버 지도 PC 길찾기처럼). 출발·도착 칸에 바로 입력하면 아래에 후보가 뜨고, 고르면 칸이 채워진다.
     "경로 찾기" → /transit (패널에 경로 목록). 출발 기본값은 내 위치 (FR-02) -->
<script setup>
import { ref, computed, watch, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import SearchRow from '@/components/common/SearchRow.vue'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { useGeolocation } from '@/composables/useGeolocation'
import { search as searchApi } from '@/api/search'

const router = useRouter()
const search = useSearchStore()
const map = useMapStore()
const geo = useGeolocation()
const { toast } = useToast()

const active = ref(search.dest ? null : 'dest') // 지금 입력 중인 칸: origin | dest | null
const text = ref({ origin: '', dest: '' })
const results = ref([])
const searching = ref(false)
const originEl = ref(null)
const destEl = ref(null)

const label = (p) => (p ? p.name : '')
function focus(which) {
  active.value = which
  text.value[which] = ''
  results.value = []
  nextTick(() => (which === 'origin' ? originEl : destEl).value?.focus())
}

let timer = null
watch(() => (active.value ? text.value[active.value] : ''), (v) => {
  clearTimeout(timer)
  if (!v || !v.trim()) { results.value = []; return }
  timer = setTimeout(async () => {
    searching.value = true
    try {
      const r = await searchApi(v.trim(), map.center.lat, map.center.lng)
      results.value = [
        ...(r.places || []).map((x) => ({ badge: '장소', name: x.name, sub: x.address, p: { name: x.name, lat: x.lat, lng: x.lng, type: 'PLACE' } })),
        ...(r.stops || []).map((x) => ({ badge: '정류장', name: `${x.name} 정류장`, sub: x.stopNumber || '', p: { name: `${x.name} 정류장`, lat: x.lat, lng: x.lng, type: 'STOP' } })),
        ...(r.stations || []).map((x) => ({ badge: '지하철', name: x.name, sub: x.line, p: { name: `${x.name}(지하철)`, lat: x.lat, lng: x.lng, type: 'STATION' } })),
      ].filter((x) => x.p.lat != null && x.p.lng != null)
    } catch (e) {
      results.value = []
    } finally {
      searching.value = false
    }
  }, 250)
})

/** 입력 전 후보: 최근 검색 중 좌표가 있는 것 */
const recentPoints = computed(() => search.recent.filter((r) => r.targetType !== 'ROUTE' && r.lat != null).map((r) => ({ badge: { STOP: '정류장', STATION: '지하철', PLACE: '장소' }[r.targetType] || '장소', name: r.name, sub: r.sub || '', p: { name: r.name, lat: r.lat, lng: r.lng, type: r.targetType } })))
const list = computed(() => (active.value && text.value[active.value].trim() ? results.value : recentPoints.value))

function choose(row) {
  if (active.value === 'origin') search.setOrigin(row.p)
  else search.setDest(row.p)
  map.setFocus({ lat: Number(row.p.lat), lng: Number(row.p.lng) })
  const next = active.value === 'origin' && !search.dest ? 'dest' : null
  active.value = null
  text.value = { origin: '', dest: '' }
  if (next) focus(next)
}
function useMe() {
  search.setOrigin({ ...MY_LOCATION })
  active.value = null
}
function swap() {
  if (!search.dest) return toast('도착지를 먼저 선택해 주세요')
  if (search.origin?.type === 'ME') return toast('내 위치는 도착지로 지정할 수 없어요')
  search.swap()
}
async function find() {
  if (!search.dest) return toast('도착지를 선택해 주세요')
  if (search.origin.name === search.dest.name) return toast('출발지와 도착지가 같아요')
  if (search.origin.type === 'ME') {
    const p = await geo.locate()
    if (p.fallback) return toast(geo.error.value || '현재 위치를 가져오지 못했어요')
    search.setOrigin({ ...MY_LOCATION, lat: p.lat, lng: p.lng })
  }
  try {
    await search.findRoutes()
    router.push('/transit')
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
  }
}
onMounted(() => {
  search.loadRecent()
  if (active.value) nextTick(() => destEl.value?.focus())
})
</script>

<template>
  <div class="wp">
    <div class="top">
      <div class="row" style="gap:6px;margin-bottom:12px">
        <button type="button" class="iconbtn" aria-label="검색으로" @click="router.push('/')"><Icon name="back" /></button>
        <h1>길찾기</h1>
        <span class="mode">대중교통</span>
      </div>
      <div class="row" style="gap:8px;align-items:stretch">
        <div class="col fields">
          <label class="f" :class="{ on: active === 'origin' }">
            <span class="dot8" style="background:#4472B8"></span>
            <input ref="originEl" :value="active === 'origin' ? text.origin : label(search.origin)" placeholder="출발지 입력" autocomplete="off" @focus="focus('origin')" @input="text.origin = $event.target.value" />
          </label>
          <label class="f" :class="{ on: active === 'dest' }">
            <span class="dot8" style="background:#FFBE87"></span>
            <input ref="destEl" :value="active === 'dest' ? text.dest : label(search.dest)" placeholder="도착지 입력" autocomplete="off" @focus="focus('dest')" @input="text.dest = $event.target.value" @keydown.enter="list[0] && choose(list[0])" />
          </label>
        </div>
        <button type="button" class="swap" aria-label="출발·도착 바꾸기" @click="swap"><Icon name="swap" /></button>
      </div>
      <button type="button" class="go" :disabled="!search.dest" @click="find"><Icon name="route" color="#fff" />경로 찾기</button>
    </div>

    <div class="body">
      <template v-if="active">
        <SearchRow v-if="active === 'origin'" badge="위치" name="내 위치 (GPS)" sub="현재 위치에서 출발" @click="useMe" />
        <div class="cap">{{ text[active].trim() ? (searching ? '검색 중…' : '검색 결과') : '최근 검색에서 고르기' }}</div>
        <SearchRow v-for="(r, i) in list" :key="i" :badge="r.badge" :name="r.name" :sub="r.sub" @click="choose(r)" />
        <div v-if="!list.length && !searching" class="empty">{{ text[active].trim() ? '검색 결과가 없어요' : '장소·정류장·역 이름을 입력하세요' }}</div>
      </template>
      <div v-else class="hint">
        출발·도착 칸을 눌러 장소를 바꿀 수 있어요.<br />경로는 카카오맵 대중교통 경로로 안내되고, 버스 구간에는 좌석 예측이 함께 나와요.
      </div>
    </div>
  </div>
</template>

<style scoped>
.wp { position: absolute; inset: 0; display: flex; flex-direction: column; background: #fff; }
.top { padding: 12px 16px 16px; border-bottom: 1px solid var(--line2); background: #FAFBFD; }
/* 폰: 상태바(노치)만큼 내린다 */
@media (max-width: 959px) { .top { padding-top: calc(var(--safe-top) + 4px); } }
h1 { font-size: 20px; font-weight: 800; letter-spacing: -.3px; }
.mode { margin-left: auto; font-size: 12px; font-weight: 700; color: var(--primary); background: var(--surf2); border-radius: 999px; padding: 4px 10px; }
.fields { flex: 1; gap: 6px; min-width: 0; }
.f { display: flex; align-items: center; gap: 10px; height: 44px; padding: 0 12px; border-radius: 8px; background: #fff; border: 1.5px solid var(--line); cursor: text; }
.f.on { border-color: var(--primary); }
.f input { flex: 1; min-width: 0; border: 0; outline: none; font-size: 14px; background: transparent; }
.swap { width: 40px; border-radius: 8px; background: #fff; border: 1.5px solid var(--line); display: flex; align-items: center; justify-content: center; }
.go { margin-top: 10px; width: 100%; height: 44px; border-radius: 8px; background: var(--primary); color: #fff; font-size: 14px; font-weight: 700; display: flex; align-items: center; justify-content: center; gap: 6px; }
.go:disabled { opacity: .45; }
.go :deep(svg) { width: 18px; height: 18px; }
.body { flex: 1; min-height: 0; overflow-y: auto; padding: 8px 16px 24px; }
.cap { font-size: 12px; font-weight: 700; color: var(--sub); padding: 12px 0 2px; }
.empty { padding: 28px 0; text-align: center; font-size: 13px; color: var(--sub); }
.hint { padding: 24px 4px; font-size: 13px; line-height: 1.7; color: var(--sub); }
:deep(.srow) { height: 52px !important; }
:deep(.srow:hover) { background: #FAFBFD; }
</style>
