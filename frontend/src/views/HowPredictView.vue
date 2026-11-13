<!-- 예측 안내 — 프로토타입 V.howpred: 현재/예측 2칸 예시, 설명, 계산에 쓰는 것 5개, 정확도(/predictions/about), 주의 문구 (FR-05) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import TopBar from '@/components/common/TopBar.vue'
import { getAbout } from '@/api/prediction'

const about = ref(null) // { modelVersion, trainedAt, factors, accuracy:{mae} }
const FACTORS = [
  ['현재 좌석과 버스 위치', '경기도 버스위치·도착정보 API, 30초 주기'],
  ['노선 · 정류장', '어느 노선의 몇 번째 정류장인지 (정류장마다 타는 사람 수가 달라요)'],
  ['요일 · 시간대', '출근 시간 풍무역과 토요일 낮 풍무역은 전혀 달라요'],
  ['과거 승하차 인원', '경기데이터드림 광역버스 승하차 데이터로 정류장별 평균 승차 인원을 학습'],
  ['탑승 확인 답변', '"타셨나요?" 알림에 답한 결과로 예측이 맞았는지 계속 보정'],
]
const mae = computed(() => about.value?.accuracy?.mae)
/** 오차 ±3석 이내 비율은 서버가 주지 않으므로 MAE 로 막대 길이를 대신 표현 (MAE 0 → 100%, 10 이상 → 0%) */
const pct = computed(() => (mae.value == null ? 0 : Math.max(0, Math.min(100, Math.round((1 - mae.value / 10) * 100)))))
onMounted(async () => {
  try {
    about.value = await getAbout()
  } catch (e) {
    about.value = null
  }
})
</script>

<template>
  <div class="scr">
    <TopBar title="예측은 어떻게 계산되나요" back="/settings" />
    <div class="scroll col" style="gap:18px;padding:4px 20px calc(32px + var(--safe-bottom))">
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
        <div class="col tile" style="background:var(--surf)">
          <span style="font-size:11px;color:var(--sub)">현재 잔여 좌석</span>
          <span class="num" style="font-size:24px;font-weight:800">9<small style="font-size:12px;font-weight:500"> 석</small></span>
          <span style="font-size:11px;color:var(--sub);line-height:1.4">버스가 <b>지금</b> 있는 곳에서의 실제 좌석이에요.</span>
        </div>
        <div class="col tile" style="background:var(--accent-soft)">
          <span style="font-size:11px">AI 예측 · 도착 시</span>
          <span class="num" style="font-size:24px;font-weight:800">2<small style="font-size:12px;font-weight:500"> 석</small></span>
          <span style="font-size:11px;line-height:1.4">버스가 <b>내 정류장에 도착할 때</b> 남아 있을 좌석. 중간 정류장에서 타는 사람을 미리 계산해요.</span>
        </div>
      </div>
      <p style="font-size:14px;line-height:1.6;color:var(--body)">지금 9석이 남아 있어도 중간 정류장 두 곳에서 평소 7명이 타면, 내 차례엔 2석뿐이에요. TDY는 이 "중간에 타는 사람 수"를 과거 데이터로 추정해서 알려줘요.</p>
      <div class="col" style="gap:8px">
        <span style="font-size:13px;font-weight:700;color:var(--sub)">계산에 쓰는 것</span>
        <div v-for="[t, d] in FACTORS" :key="t" class="row" style="gap:12px;align-items:flex-start;padding:10px 12px;border-radius:12px;background:var(--surf)">
          <span class="dot8" style="background:var(--primary);margin-top:6px"></span>
          <span class="col" style="gap:2px"><span style="font-size:14px;font-weight:700">{{ t }}</span><span style="font-size:12px;color:var(--sub);line-height:1.45">{{ d }}</span></span>
        </div>
      </div>
      <div class="col" style="gap:8px">
        <span style="font-size:13px;font-weight:700;color:var(--sub)">얼마나 맞나요</span>
        <div class="col" style="padding:14px;border-radius:14px;border:1.5px solid var(--line);gap:10px">
          <div class="row" style="justify-content:space-between">
            <span style="font-size:13px">{{ mae != null ? '최근 7일 · 평균 오차' : '최근 7일 · 오차 ±3석 이내' }}</span>
            <b class="num" style="font-size:18px;font-weight:800">{{ mae != null ? `±${Number(mae).toFixed(1)}석` : '[측정 전]' }}</b>
          </div>
          <div style="height:8px;border-radius:4px;background:var(--surf);position:relative;overflow:hidden"><span style="position:absolute;left:0;top:0;bottom:0;background:var(--primary);border-radius:4px" :style="`width:${pct}%`"></span></div>
          <span style="font-size:12px;color:var(--sub);line-height:1.5">서비스가 쌓는 실제 탑승 데이터로 정확도를 매주 다시 계산해요. 데이터가 적은 노선·시간대는 예측 숫자 옆에 <span class="pill" style="background:var(--surf2);color:var(--primary);padding:1px 6px">참고용</span> 표시가 붙어요.</span>
          <span v-if="about" style="font-size:11px;color:var(--cap)">모델 {{ about.modelVersion }}{{ about.trainedAt ? ' · 학습 ' + String(about.trainedAt).slice(0, 10) : '' }}</span>
        </div>
      </div>
      <div style="padding:12px 14px;border-radius:12px;background:#FFF8DF;font-size:12px;color:var(--body);line-height:1.5"><b>예측은 추정값이에요.</b> 단체 승차, 사고, 임시 증차처럼 과거 데이터에 없는 일은 반영되지 않아요. 만석이 걱정되면 예측 좌석이 여유 있는 다른 노선을 함께 확인해 주세요.</div>
    </div>
  </div>
</template>

<style scoped>
.tile { padding: 12px 14px; border-radius: 14px; gap: 4px; }
</style>
