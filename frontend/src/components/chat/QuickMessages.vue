<!-- 원탭 메시지 — 입력창 바로 위 가로 스크롤 버튼. 정류장 종류에 따라 구성이 달라진다 (API.md §12)
     · 일반 정류장(광역버스 없음): "정류장에 사람이 많아요" "정류장이 한산해요" — 누르면 바로 전송
     · 광역버스 정류장: 위 둘 + "만석이에요" "줄이 길어요" — 이 둘은 그 정류장에 정차하는 광역(EXPRESS) 노선을 먼저 고르고
       "{노선번호}번 만석이에요" 형태로 바로 전송 (확인 절차 없음)
     중복 전송 방지: 전송 중(sending)이거나 글쓰기 불가(canWrite=false)면 모두 비활성 -->
<script setup>
import { ref, computed, watch } from 'vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import { typeLabel } from '@/utils/format'

const props = defineProps({
  canWrite: { type: Boolean, default: false },
  sending: { type: Boolean, default: false },
  /** 글이 올라갈 정류장에 정차하는 광역(EXPRESS) 노선 — 비어 있으면 일반 정류장으로 본다 */
  expressRoutes: { type: Array, default: () => [] },
  /** 노선 선택 창 제목에 쓰는 정류장 이름 */
  stopName: { type: String, default: '' },
})
const emit = defineEmits(['send'])

/** 모든 정류장에서 쓰는 문구 (바로 전송) */
const COMMON = ['정류장에 사람이 많아요', '정류장이 한산해요']
/** 광역버스 정류장에서만 쓰는 문구 (노선을 고른 뒤 "{번호}번 {문구}" 로 전송) */
const EXPRESS_ONLY = ['만석이에요', '줄이 길어요']

const hasExpress = computed(() => props.expressRoutes.length > 0)
const items = computed(() => [
  ...COMMON.map((label) => ({ label, needsRoute: false })),
  ...(hasExpress.value ? EXPRESS_ONLY.map((label) => ({ label, needsRoute: true })) : []),
])

/** 노선 선택 창에서 고르는 중인 문구 (null 이면 닫힘) */
const picking = ref(null)

function tap(item) {
  if (!props.canWrite || props.sending) return
  if (item.needsRoute) {
    picking.value = item.label
    return
  }
  emit('send', item.label)
}
/** 노선을 고르면 창을 닫고 바로 전송 */
function pickRoute(route) {
  const label = picking.value
  picking.value = null
  if (!label || !props.canWrite || props.sending) return
  emit('send', `${route.number}번 ${label}`)
}
function cancel() {
  picking.value = null
}
// 글쓰기 권한을 잃으면(100m 밖으로 나감 등) 선택 창도 닫는다
watch(() => props.canWrite, (v) => { if (!v) picking.value = null })
</script>

<template>
  <div class="quicks" role="group" aria-label="원탭 메시지">
    <button
      v-for="it in items"
      :key="it.label"
      type="button"
      class="quick"
      :disabled="!canWrite || sending"
      @click="tap(it)"
    >{{ it.label }}</button>
  </div>

  <!-- 노선 선택: 기존 .sheet 스타일의 작은 바텀시트 -->
  <div v-if="picking" class="pickwrap">
    <div class="pickscrim" @click="cancel"></div>
    <div class="picksheet" role="dialog" aria-modal="true" aria-label="버스 노선 선택">
      <span class="handle"></span>
      <div class="col" style="gap:2px">
        <strong class="pt">어느 버스인가요?</strong>
        <span class="ps">{{ stopName }}에 정차하는 광역버스 · 고르면 “{{ picking }}” 로 바로 올라가요</span>
      </div>
      <div class="plist">
        <button v-for="r in expressRoutes" :key="r.routeId || r.number" type="button" class="prow" @click="pickRoute(r)">
          <RouteBadge :route="r" :size="13" />
          <span class="col" style="gap:1px;min-width:0;text-align:left">
            <span class="ellipsis pn">{{ r.number }}번 {{ picking }}</span>
            <span class="ellipsis pd">{{ typeLabel(r) }}<template v-if="r.destination"> · {{ r.destination }} 방면</template></span>
          </span>
        </button>
      </div>
      <button type="button" class="pcancel" @click="cancel">취소</button>
    </div>
  </div>
</template>

<style scoped>
.quicks { display: flex; gap: 8px; overflow-x: auto; padding: 2px 0; scrollbar-width: none; }
.quicks::-webkit-scrollbar { display: none; }
.quick { flex-shrink: 0; height: 36px; padding: 0 14px; border-radius: 999px; background: var(--surf); color: var(--body); font-size: 13px; font-weight: 500; white-space: nowrap; border: 1px solid var(--line2); }
.quick:hover:not(:disabled), .quick:active:not(:disabled) { background: var(--surf2); }
.quick:disabled { opacity: .5; cursor: not-allowed; }

/* 노선 선택 바텀시트 — 메신저 화면(.scr) 위에 덮는다 */
.pickwrap { position: absolute; inset: 0; z-index: 40; }
.pickscrim { position: absolute; inset: 0; background: rgba(16,41,78,.28); }
.picksheet { position: absolute; left: 0; right: 0; bottom: 0; background: #fff; border-radius: 24px 24px 0 0; box-shadow: var(--shadow-sheet); padding: 12px 18px calc(16px + var(--safe-bottom)); display: flex; flex-direction: column; gap: 12px; max-height: 70%; }
.pt { font-size: 16px; font-weight: 800; letter-spacing: -.3px; color: var(--navy); }
.ps { font-size: 11.5px; color: var(--sub); line-height: 1.45; }
.plist { display: flex; flex-direction: column; gap: 6px; overflow-y: auto; }
.prow { display: flex; align-items: center; gap: 10px; min-height: 52px; padding: 8px 10px; border-radius: 12px; background: var(--surf); text-align: left; }
.prow:hover, .prow:active { background: var(--surf2); }
.pn { font-size: 14px; font-weight: 700; color: var(--navy); }
.pd { font-size: 11.5px; color: var(--sub); }
.pcancel { height: 46px; border-radius: 12px; background: var(--surf); color: var(--body); font-size: 14px; font-weight: 700; flex-shrink: 0; }
</style>
