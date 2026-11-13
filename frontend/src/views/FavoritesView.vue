<!-- 즐겨찾기 — 프로토타입 V.favorites: 정류장(도착 최대 3건)·노선·장소 3그룹, 편집 모드(삭제·위/아래 순서), 실행취소 토스트(같은 body 재POST) (FR-09) -->
<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import TopBar from '@/components/common/TopBar.vue'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import { useFavoriteStore } from '@/stores/favorite'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'
import { etaText, typeLabel, arrivingOnly } from '@/utils/format'

const router = useRouter()
const fav = useFavoriteStore()
const map = useMapStore()
const { toast } = useToast()
const editing = ref(false)

/** 그룹별 삭제: 같은 body 로 다시 POST 하면 되돌릴 수 있다 (API.md §11) */
async function del(kind, item) {
  let body
  let label
  if (kind === 'stops') {
    body = { targetType: 'STOP', targetId: item.stop.stopId, name: item.stop.name }
    label = `${item.stop.name} 정류장`
  } else if (kind === 'routes') {
    body = { targetType: 'ROUTE', targetId: item.route.routeId, name: item.route.number }
    label = item.route.number
  } else {
    body = { targetType: 'PLACE', name: item.name, address: item.address, lat: item.lat, lng: item.lng }
    label = item.name
  }
  try {
    await fav.removeById(item.id)
    toast(`${label} 삭제됨`, {
      actionLabel: '되돌리기',
      onAction: async () => {
        try {
          await fav.add(body)
          toast('되돌렸어요')
        } catch (e) {
          toast('되돌리지 못했어요')
        }
      },
    })
  } catch (e) {
    toast(e?.message || '삭제에 실패했어요')
  }
}
async function toggleEdit() {
  if (editing.value) {
    try {
      await fav.saveOrder()
    } catch (e) {
      toast('순서 저장에 실패했어요')
    }
  }
  editing.value = !editing.value
}
/** 즐겨찾기 정류장의 도착 목록 중 접근 중인 버스만 (서버가 NO_BUS 행을 섞어 줄 수 있다) */
function live(f) {
  return arrivingOnly(f.arrivals)
}
function goStop(stop) {
  map.setFocus({ lat: stop.lat, lng: stop.lng, stopId: stop.stopId })
  router.push(`/stops/${stop.stopId}`)
}
function goPlace(p) {
  router.push({ path: '/place', query: { name: p.name, address: p.address, lat: p.lat, lng: p.lng } })
}
onMounted(() => fav.load().catch((e) => toast(e?.message || '즐겨찾기를 불러오지 못했어요')))
</script>

<template>
  <div class="scr gray">
    <div class="hdr" style="justify-content:space-between;padding-bottom:12px">
      <div class="row" style="gap:4px"><button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/')"><Icon name="back" /></button><h1>즐겨찾기</h1></div>
      <button type="button" style="height:36px;padding:0 12px;border-radius:10px;font-size:13px;font-weight:700" :style="editing ? 'color:#fff;background:#4472B8' : 'color:#4472B8'" @click="toggleEdit">{{ editing ? '완료' : '편집' }}</button>
    </div>
    <div class="scroll col" style="gap:10px;padding:0 16px 28px">
      <!-- 정류장 -->
      <span class="grp">정류장</span>
      <div class="col" style="gap:10px">
        <div v-for="(f, i) in fav.stops" :key="f.id" class="row" style="gap:8px">
          <button v-if="editing" type="button" class="delbtn" aria-label="삭제" @click="del('stops', f)"><Icon name="minus" /></button>
          <button type="button" class="card fcard" :disabled="editing" @click="!editing && goStop(f.stop)">
            <div class="row" style="gap:10px">
              <RouteBadge v-if="live(f)[0]" :route="live(f)[0]" badge-style="min-width:56px;text-align:center" />
              <span class="ellipsis" style="flex:1;font-size:16px;font-weight:800;letter-spacing:-.3px">{{ f.stop.name }} 정류장</span>
              <span v-if="!editing && live(f)[0]" class="num" style="font-size:20px;font-weight:800;color:var(--primary)">{{ etaText(live(f)[0].arrivalSec) }}</span>
            </div>
            <template v-if="!editing">
              <div v-for="(a, k) in live(f).slice(0, 3)" :key="k" class="row" style="gap:8px;font-size:13px;color:var(--sub)">
                <span v-if="k === 0">{{ f.stop.direction || '' }}{{ f.stop.direction ? ' · ' : '' }}{{ f.stop.stopNumber }}</span>
                <span v-else class="row" style="gap:6px"><RouteBadge :route="a" :size="11" /><span class="num">{{ etaText(a.arrivalSec) }}</span></span>
                <span style="margin-left:auto">
                  <template v-if="a.remainSeat != null">현재 <b class="num" style="color:var(--navy);font-size:14px">{{ a.remainSeat }}<span style="font-size:12px;font-weight:600;color:var(--sub)">/{{ a.capacity || 45 }}</span>석</b> → 예측 <b class="num" style="padding:1px 7px;border-radius:6px;background:var(--accent-soft);color:var(--navy)">{{ a.predictedSeat ?? '-' }}석</b></template>
                  <template v-else>혼잡도 {{ a.congestion || '보통' }}</template>
                </span>
              </div>
              <div v-if="!live(f).length" style="font-size:13px;color:var(--sub)">{{ f.stop.direction || '' }}{{ f.stop.direction ? ' · ' : '' }}{{ f.stop.stopNumber }} · 접근 중인 버스 없음</div>
            </template>
          </button>
          <span v-if="editing" class="col movers">
            <button type="button" aria-label="위로" :disabled="i === 0" @click="fav.move('stops', i, -1)"><Icon name="up" /></button>
            <button type="button" aria-label="아래로" :disabled="i === fav.stops.length - 1" @click="fav.move('stops', i, 1)"><Icon name="down" /></button>
          </span>
        </div>
        <div v-if="!fav.stops.length" class="emptybox">저장한 정류장이 없어요</div>
      </div>
      <!-- 노선 -->
      <span class="grp" style="padding-top:12px">노선</span>
      <div class="col" style="gap:10px">
        <div v-for="(f, i) in fav.routes" :key="f.id" class="row" style="gap:8px">
          <button v-if="editing" type="button" class="delbtn" aria-label="삭제" @click="del('routes', f)"><Icon name="minus" /></button>
          <button type="button" class="card fcard" style="gap:6px" :disabled="editing" @click="!editing && router.push(`/routes/${f.route.routeId}`)">
            <div class="row" style="gap:10px">
              <RouteBadge :route="f.route" badge-style="min-width:56px;text-align:center" />
              <span class="ellipsis" style="flex:1;font-size:15px;font-weight:700">{{ f.route.destination }} 방면</span>
              <span v-if="!editing && f.route.headwayMin" class="num" style="font-size:13px;color:var(--sub)">배차 {{ f.route.headwayMin }}분</span>
            </div>
            <div v-if="!editing" class="ellipsis" style="font-size:12px;color:var(--sub)">{{ f.route.origin }} ⇄ {{ f.route.destination }} · {{ typeLabel(f.route) }}{{ f.route.firstBus ? ' · 첫차 ' + f.route.firstBus : '' }}</div>
          </button>
          <span v-if="editing" class="col movers">
            <button type="button" aria-label="위로" :disabled="i === 0" @click="fav.move('routes', i, -1)"><Icon name="up" /></button>
            <button type="button" aria-label="아래로" :disabled="i === fav.routes.length - 1" @click="fav.move('routes', i, 1)"><Icon name="down" /></button>
          </span>
        </div>
        <div v-if="!fav.routes.length" class="emptybox">저장한 노선이 없어요</div>
      </div>
      <!-- 장소 -->
      <span class="grp" style="padding-top:12px">장소</span>
      <div class="col" style="gap:10px">
        <div v-for="(f, i) in fav.places" :key="f.id" class="row" style="gap:8px">
          <button v-if="editing" type="button" class="delbtn" aria-label="삭제" @click="del('places', f)"><Icon name="minus" /></button>
          <button type="button" class="card fcard" style="gap:4px" :disabled="editing" @click="!editing && goPlace(f)">
            <div class="row" style="gap:10px">
              <span class="badge" style="background:var(--accent-soft);color:var(--navy);font-size:12px">장소</span>
              <span class="ellipsis" style="flex:1;font-size:15px;font-weight:700">{{ f.name }}</span>
            </div>
            <div v-if="!editing" class="ellipsis" style="font-size:12px;color:var(--sub)">{{ f.address }}</div>
          </button>
          <span v-if="editing" class="col movers">
            <button type="button" aria-label="위로" :disabled="i === 0" @click="fav.move('places', i, -1)"><Icon name="up" /></button>
            <button type="button" aria-label="아래로" :disabled="i === fav.places.length - 1" @click="fav.move('places', i, 1)"><Icon name="down" /></button>
          </span>
        </div>
        <div v-if="!fav.places.length" class="emptybox">저장한 장소가 없어요</div>
      </div>
      <button v-if="!editing" type="button" class="row addbtn" @click="router.push('/')"><Icon name="plus" color="#5A6B86" /><span>정류장이나 노선 추가</span></button>
    </div>
  </div>
</template>

<style scoped>
.grp { font-size: 13px; font-weight: 700; color: var(--sub); padding: 2px 4px; }
.fcard { flex: 1; gap: 8px; padding: 14px 16px; border-radius: 16px; border: 1.5px solid var(--surf2); box-shadow: none; min-width: 0; }
.fcard:disabled { cursor: default; }
.delbtn { width: 26px; height: 26px; border-radius: 50%; background: var(--warn-soft); display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
.movers { width: 40px; gap: 2px; flex-shrink: 0; }
.movers button { width: 40px; height: 30px; border-radius: 8px; background: #fff; display: flex; align-items: center; justify-content: center; }
.movers button:disabled { opacity: .3; }
.emptybox { padding: 22px; text-align: center; font-size: 13px; color: var(--sub); background: #fff; border-radius: 16px; }
.addbtn { margin-top: 12px; height: 52px; border-radius: 14px; border: 1.5px dashed var(--chk-border); justify-content: center; gap: 8px; color: var(--sub); font-size: 14px; font-weight: 500; width: 100%; }
</style>
