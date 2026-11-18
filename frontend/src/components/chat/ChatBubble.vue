<!-- 메신저 말풍선 — 프로토타입 .msg/.msg.me: 아바타 18px 원 + 정류장 태그 + 닉네임 + 시각, 내 글은 오른쪽 primary (API.md §12) -->
<script setup>
import { isoToHHMM } from '@/utils/time'
defineProps({ message: { type: Object, required: true }, hereStopId: { type: [String, Number], default: null } })
</script>

<template>
  <div class="col" style="gap:4px" :style="`align-items:${message.mine ? 'flex-end' : 'flex-start'}`">
    <span class="row" style="gap:6px;font-size:11px;color:var(--sub)">
      <span style="width:18px;height:18px;border-radius:50%;display:inline-block" :style="`background:${message.avatarColor || '#B0E6E6'}`"></span>
      <span
        style="padding:1px 6px;border-radius:5px;font-weight:700"
        :style="String(message.stopId) === String(hereStopId) ? 'background:#DCE3F0;color:#4472B8' : 'background:#F7F7F7;color:#5A6B86'"
      >{{ message.stopName }}</span>
      <b>{{ message.nickname }}</b><span class="num">{{ isoToHHMM(message.createdAt) }}</span>
    </span>
    <span class="msg" :class="{ me: message.mine }">{{ message.content }}</span>
  </div>
</template>
