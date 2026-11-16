<!-- 검색 결과/최근 기록 행 — 프로토타입 .srow: 높이 56, 좌측 36×36 박스(노선은 도색), 이름 15px + 부제 12px (FR-02, FR-10) -->
<script setup>
import Icon from '@/components/common/Icon.vue'
defineProps({
  badge: { type: String, default: '' }, // 박스 글자 (노선번호 / 정류장 / 지하철 / 장소 / 위치)
  badgeClass: { type: String, default: '' }, // red|green|blue|yellow (노선)
  badgeStyle: { type: String, default: '' },
  name: { type: String, default: '' },
  sub: { type: String, default: '' },
  nameStyle: { type: String, default: '' },
  height: { type: Number, default: 56 },
  chevColor: { type: String, default: '#66769A' },
  deletable: { type: Boolean, default: false },
  chat: { type: Boolean, default: false }, // 정류장 행: 익명 게시판 아이콘을 함께 보여 준다
})
defineEmits(['click', 'delete', 'chat'])
</script>

<template>
  <div class="srow" :style="`height:${height}px`">
    <span class="bx" :class="badgeClass" :style="badgeStyle"><slot name="badge">{{ badge }}</slot></span>
    <button type="button" class="col" style="flex:1;gap:1px;min-width:0;text-align:left" @click="$emit('click')">
      <span class="ellipsis" style="font-size:15px;font-weight:500" :style="nameStyle">{{ name }}</span>
      <span v-if="sub" class="ellipsis" style="font-size:12px;color:var(--sub)">{{ sub }}</span>
    </button>
    <!-- 익명 게시판 바로가기: 이 아이콘을 눌렀을 때만 메신저로 간다 (행을 누르면 기존처럼 정류장 상세) -->
    <button v-if="chat" type="button" class="iconbtn chatbtn" aria-label="이 정류장 익명 메신저" title="이 정류장 익명 메신저" @click.stop="$emit('chat')"><Icon name="chat" color="#4472B8" /></button>
    <button v-if="deletable" type="button" class="iconbtn" aria-label="기록 삭제" @click="$emit('delete')"><Icon name="x" /></button>
    <Icon v-else name="chev" :color="chevColor" />
  </div>
</template>

<style scoped>
.chatbtn { flex-shrink: 0; width: 32px; height: 32px; border-radius: 9px; display: flex; align-items: center; justify-content: center; background: var(--surf2); }
.chatbtn:hover { background: #CBD9EE; }
</style>
