<!-- 장소 선택 패널 — 루틴 등록 1단계: 출발/도착 "장소"(집·회사·정류장·역 무엇이든) 검색. 통합 검색(/search)의 장소·정류장·역 결과, 즐겨찾기 장소, 내 위치(GPS), 다른 루틴의 장소를 고를 수 있다.
     선택 결과는 Place { name, lat, lng } 로 emit (FR-06) -->
<script setup>
import { ref, watch, onMounted, computed } from 'vue'
import Icon from '@/components/common/Icon.vue'
import { search as searchApi } from '@/api/search'
import { useMapStore } from '@/stores/map'
import { useFavoriteStore } from '@/stores/favorite'
import { useRoutineStore } from '@/stores/routine'
import { useGeolocation } from '@/composables/useGeolocation'
import { useToast } from '@/composables/useToast'

const props = defineProps({
  which: { type: String, default: 'from' }, // from | to
  current: { type: Object, default: null }, // 지금 선택된 Place
  /** 검색어를 밖에서 받을 때 (루틴 1단계: 출발·도착 칸에 바로 입력). null 이면 이 패널이 자기 검색창을 보여 준다 */
  query: { type: String, default: null },
})
const emit = defineEmits(['select'])

const own = ref('')
const q = computed(() => (props.query == null ? own.value : props.query))
const hits = ref([]) // [{ name, sub, lat, lng }]
const loading = ref(false)
const inputEl = ref(null)
const map = useMapStore()
const favorites = useFavoriteStore()
const routines = useRoutineStore()
const geo = useGeolocation()
const { toast } = useToast()

/** 자주 쓰는 장소: 즐겨찾기 장소 + 다른 루틴의 출발/도착 (중복 제거, 최대 8) */
const recent = computed(() => {
  const out = []
  const seen = new Set()
  const push = (p) => {
    if (!p || p.lat == null) return
    const k = `${Number(p.lat).toFixed(4)},${Number(p.lng).toFixed(4)}`
    if (seen.has(k)) return
    seen.add(k)
    out.push({ name: p.name, lat: Number(p.lat), lng: Number(p.lng) })
  }
  favorites.places.forEach(push)
  routines.list.forEach((r) => {
    push(r.from)
    push(r.to)
  })
  return out.slice(0, 8)
})

let timer = null
watch(q, (v) => {
  clearTimeout(timer)
  if (!v.trim()) {
    hits.value = []
    return
  }
  timer = setTimeout(async () => {
    loading.value = true
    try {
      const res = await searchApi(v.trim(), map.center.lat, map.center.lng)
      const out = []
      for (const x of res.places || []) out.push({ kind: '장소', name: x.name, sub: x.address, lat: x.lat, lng: x.lng })
      for (const x of res.stops || []) out.push({ kind: '정류장', name: x.name, sub: `정류장 ${x.stopNumber || ''}`, lat: x.lat, lng: x.lng })
      for (const x of res.stations || []) out.push({ kind: '역', name: x.name + '역', sub: x.line, lat: x.lat, lng: x.lng })
      hits.value = out.filter((h) => h.lat != null && h.lng != null).slice(0, 8)
    } catch (e) {
      hits.value = []
    } finally {
      loading.value = false
    }
  }, 300)
})
async function useMe() {
  try {
    const p = await geo.locate()
    if (p.fallback) return toast('현재 위치를 가져오지 못했어요')
    emit('select', { name: '내 위치', lat: p.lat, lng: p.lng })
  } catch (e) {
    toast('현재 위치를 가져오지 못했어요')
  }
}
const pick = (h) => emit('select', { name: h.name, lat: Number(h.lat), lng: Number(h.lng) })
onMounted(() => { if (props.query == null) inputEl.value?.focus() })
const isCur = (p) => props.current && Number(props.current.lat).toFixed(4) === Number(p.lat).toFixed(4) && Number(props.current.lng).toFixed(4) === Number(p.lng).toFixed(4)
</script>

<template>
  <div class="col" style="gap:8px;padding:10px 12px 12px;margin-top:8px;border-radius:12px;background:var(--surf)">
    <div v-if="query == null" class="row" style="gap:8px;height:44px;padding:0 12px;border-radius:12px;background:#fff;border:1.5px solid var(--primary)">
      <Icon name="search" color="#4472B8" :size="18" />
      <!-- v-model 은 한글 조합이 끝나야 값이 바뀌어 마지막 글자가 검색에서 빠진다 → input 이벤트로 바로 받는다 -->
      <input ref="inputEl" :value="own" @input="own = $event.target.value" :placeholder="`${which === 'from' ? '출발' : '도착'} 장소 · 정류장 · 역 검색`" autocomplete="off" style="flex:1;min-width:0;border:0;background:transparent;font-size:14px;outline:none" />
    </div>
    <div class="col" style="gap:8px">
      <template v-if="q.trim()">
        <div v-if="hits.length" class="col">
          <button v-for="(h, i) in hits" :key="i" type="button" class="row" style="gap:10px;height:44px;text-align:left;border-bottom:1px solid var(--line2)" @click="pick(h)">
            <span class="pill" style="background:var(--surf2);color:var(--navy);font-size:10px;padding:2px 6px;flex-shrink:0">{{ h.kind }}</span>
            <span class="col" style="flex:1;min-width:0">
              <span class="ellipsis" style="font-size:14px" :style="`font-weight:${isCur(h) ? 800 : 500}`">{{ h.name }}</span>
              <span class="ellipsis" style="font-size:11px;color:var(--cap)">{{ h.sub }}</span>
            </span>
            <Icon name="chev" />
          </button>
        </div>
        <div v-else style="padding:10px 0;font-size:13px;color:var(--sub);text-align:center">{{ loading ? '검색 중…' : '검색결과를 찾을 수 없음' }}</div>
      </template>
      <template v-else>
        <button type="button" class="row" style="gap:8px;height:40px;font-size:13px;font-weight:700;color:var(--primary)" @click="useMe"><Icon name="locate" color="#4472B8" :size="16" />내 위치 (GPS)로</button>
        <span style="font-size:11px;color:var(--cap)">즐겨찾기 · 다른 루틴의 장소</span>
        <div v-if="recent.length" style="display:flex;flex-wrap:wrap;gap:6px">
          <button v-for="(p, i) in recent" :key="i" type="button" class="pill" style="height:30px;padding:0 10px;font-size:12px;border:1px solid var(--surf2)" :style="isCur(p) ? 'background:#10294E;color:#fff' : 'background:#fff;color:#35496B'" @click="pick(p)">{{ p.name }}</button>
        </div>
        <span v-else style="font-size:12px;color:var(--sub)">장소·정류장·역 이름으로 검색해 주세요</span>
      </template>
    </div>
  </div>
</template>
