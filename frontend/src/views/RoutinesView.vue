<!-- 내 루틴 — 프로토타입 V.routines: 루틴 카드 목록(이름·알림 토글·지도 표시 토글·구간·경로 요약·알림 시각·요일), 지도 표시 전체 켜기/끄기, + 추가, 빈 상태 안내 (FR-06, FR-07) -->
<script setup>
import { onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import RoutineCard from '@/components/routine/RoutineCard.vue'
import { useRoutineStore } from '@/stores/routine'
import { useMapStore } from '@/stores/map'
import { useToast } from '@/composables/useToast'

const router = useRouter()
const routines = useRoutineStore()
const map = useMapStore()
const { toast } = useToast()

async function toggle(r, on) {
  try {
    await routines.toggle(r.id, on)
    toast(`${r.name} 알림 ${on ? '켬' : '끔'}`)
  } catch (e) {
    toast(e?.message || '변경에 실패했어요')
  }
}
async function toggleMap(r, on) {
  try {
    await routines.setShowOnMap(r.id, on)
    toast(`${r.name} 경로를 지도에 ${on ? '표시' : '숨김'}`)
  } catch (e) {
    toast(e?.message || '변경에 실패했어요')
  }
}
const allOn = computed(() => routines.list.length > 0 && routines.list.every((r) => r.showOnMap !== false))
async function toggleAllMap() {
  try {
    await routines.setShowOnMapAll(!allOn.value)
    toast(allOn.value ? '모든 루틴 경로를 지도에 표시해요' : '지도에서 루틴 경로를 모두 숨겼어요')
  } catch (e) {
    toast(e?.message || '변경에 실패했어요')
  }
}
onMounted(() => routines.load().catch((e) => toast(e?.message || '루틴을 불러오지 못했어요')))
</script>

<template>
  <div class="scr gray">
    <div class="hdr" style="justify-content:space-between;padding-bottom:12px">
      <div class="row" style="gap:4px"><button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/')"><Icon name="back" /></button><h1>내 루틴</h1></div>
      <button type="button" class="iconbtn" aria-label="루틴 추가" style="background:var(--primary)" @click="router.push('/routines/new')"><Icon name="plus" /></button>
    </div>
    <div class="scroll col" style="gap:12px;padding:8px 16px 24px">
      <button v-if="routines.list.length" type="button" class="row" style="gap:8px;justify-content:space-between;padding:10px 14px;border-radius:12px;background:#fff;border:1.5px solid var(--line);font-size:13px" @click="toggleAllMap">
        <span class="row" style="gap:8px"><Icon name="routeMap" /><span style="font-weight:700">루틴 경로를 지도에 항상 표시</span></span>
        <span style="font-size:12px;font-weight:700;color:var(--primary)">{{ allOn ? '모두 끄기' : '모두 켜기' }}</span>
      </button>
      <RoutineCard v-for="r in routines.list" :key="r.id" :routine="r" @edit="router.push(`/routines/${r.id}`)" @toggle="toggle" @toggle-map="toggleMap" @incident="(i) => map.showIncident(i.incidentId)" />
      <div v-if="!routines.list.length && routines.loaded" style="padding:60px 20px;text-align:center;color:var(--sub);font-size:14px;line-height:1.6">아직 루틴이 없어요.<br />오른쪽 위 + 로 출근 루틴을 만들어 보세요.</div>
    </div>
    <div style="margin:auto 16px calc(32px + var(--safe-bottom));font-size:12px;color:var(--cap);text-align:center;flex-shrink:0">루틴을 누르면 수정할 수 있어요 · 토글로 알림 on/off</div>
  </div>
</template>
