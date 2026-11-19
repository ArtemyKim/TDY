<!-- 메신저 말풍선 — 프로토타입 .msg/.msg.me: 아바타 18px 원 + 정류장 태그 + 닉네임 + 시각, 내 글은 오른쪽 primary (API.md §12)
     참여·신뢰도 규칙(2026-11-17):
     · 모든 글에 경과 시간("3분 전")을 크게 표시한다 — 버스 정보는 몇 분 만에 바뀌므로
     · 종류별 유효시간(통과 3분·좌석 5분·혼잡도 10분·자유글 24시간)이 지나면 흐리게 + "지난 정보", 👍 도 받지 않는다
     · 👍 도움됐어요: 한 계정이 한 번(한 번 더 누르면 취소). 내 글에는 누를 수 없다
     · 작성자 신뢰도 80~100 → 닉네임 옆 ✓ / 30~49 → 글을 접어서 표시(눌러야 펼쳐짐) -->
<script setup>
import { ref, computed } from 'vue'
import Icon from '@/components/common/Icon.vue'
import { isoToHHMM, agoFrom } from '@/utils/time'

const props = defineProps({
  message: { type: Object, required: true },
  hereStopId: { type: [String, Number], default: null },
  /** 정류장 태그에 쓸 이름 — 같은 이름 정류장이 여러 개면 방면이 붙은 이름이 들어온다 ("구로구청 → 구로고등학교") */
  stopLabel: { type: String, default: '' },
  /** 정류장 태그를 붙일지 — 여러 정류장 글이 섞이는 "전체" 탭에서만 필요하다 (한 정류장만 볼 때는 군더더기) */
  showStop: { type: Boolean, default: true },
  /** 부모가 1분마다 올려 주는 시계(ms) — 경과 시간·유효시간 표시가 같이 갱신되게 */
  now: { type: Number, default: () => Date.now() },
})
const emit = defineEmits(['like', 'remove'])

/** 내 글 지우기를 한 번 더 묻는 중 (되돌릴 수 없다) */
const asking = ref(false)

/** 접힌 글을 펼쳤나 */
const opened = ref(false)

const ago = computed(() => agoFrom(props.now, props.message.createdAt))
/** 유효시간이 지난 제보 — 흐리게 + "지난 정보", 👍 불가 */
const stale = computed(() => {
  const valid = props.message.validMin
  if (!valid || !props.message.createdAt) return false
  const t = new Date(props.message.createdAt).getTime()
  if (Number.isNaN(t)) return false
  return props.now - t > valid * 60000
})
/** 신뢰도 30~49 작성자의 글은 접어서 보여 준다 */
const folded = computed(() => !!props.message.folded && !opened.value)
const likeCount = computed(() => props.message.likeCount || 0)
</script>

<template>
  <div class="col bubble" :class="{ stale }" style="gap:4px" :style="`align-items:${message.mine ? 'flex-end' : 'flex-start'}`">
    <span class="row meta" style="gap:6px">
      <span class="avatar" :style="`background:${message.avatarColor || '#B0E6E6'}`"></span>
      <span
        v-if="showStop"
        class="stoptag"
        :style="String(message.stopId) === String(hereStopId) ? 'background:#DCE3F0;color:#4472B8' : 'background:#F7F7F7;color:#5A6B86'"
      >{{ stopLabel || message.stopName }}</span>
      <b>{{ message.nickname }}</b>
      <!-- 신뢰도 80~100 -->
      <span v-if="message.verified" class="vtick" title="제보가 꾸준히 도움이 된 계정이에요"><Icon name="check" color="#7A8771" :size="11" /></span>
      <!-- 경과 시간은 크게, 정확한 시각은 툴팁에 -->
      <span class="ago" :title="isoToHHMM(message.createdAt)">{{ ago }}</span>
      <span v-if="stale" class="old">지난 정보</span>
    </span>

    <!-- 접힌 글: 눌러야 펼쳐진다 -->
    <button v-if="folded" type="button" class="msg foldbtn" @click="opened = true">
      눌러서 보기<span class="foldhint">· 아직 제보가 적게 쌓인 계정이에요</span>
    </button>
    <span v-else class="msg" :class="{ me: message.mine }">{{ message.content }}</span>

    <!-- 👍 도움됐어요 — 내 글에는 없고, 유효시간이 지나면 수만 남는다 -->
    <span v-if="!message.mine && !folded" class="likerow">
      <button
        type="button"
        class="likebtn"
        :class="{ on: message.liked }"
        :disabled="stale && !message.liked"
        :title="message.liked ? '한 번 더 누르면 취소돼요' : (stale ? '유효시간이 지난 제보에는 누를 수 없어요' : '이 제보가 도움이 됐어요')"
        @click="emit('like', message)"
      >
        <Icon :name="message.liked ? 'thumbOn' : 'thumb'" :size="13" />
        <b v-if="likeCount" class="num">{{ likeCount }}</b>
      </button>
    </span>
    <!-- 내 글: 받은 👍 수와 지우기. 되돌릴 수 없어서 한 번 더 묻는다 -->
    <span v-else-if="message.mine" class="likerow mycount">
      <template v-if="likeCount"><Icon name="thumbOn" :size="12" /><b class="num">{{ likeCount }}</b></template>
      <button v-if="!asking" type="button" class="delbtn" @click="asking = true">삭제</button>
      <template v-else>
        <span class="delq">지울까요?</span>
        <button type="button" class="delbtn" @click="asking = false">취소</button>
        <button type="button" class="delbtn warn" @click="asking = false; emit('remove', message)">지우기</button>
      </template>
    </span>
    <!-- 접힌 남의 글: 받은 👍 수만 -->
    <span v-else-if="likeCount" class="likerow mycount">
      <Icon name="thumbOn" :size="12" /><b class="num">{{ likeCount }}</b>
    </span>
  </div>
</template>

<style scoped>
/* 유효시간이 지난 제보는 흐리게 (글은 그대로 읽을 수 있다) */
.bubble.stale { opacity: .55; }
.meta { font-size: 11px; color: var(--sub); }
.avatar { width: 18px; height: 18px; border-radius: 50%; display: inline-block; flex-shrink: 0; }
.stoptag { padding: 1px 6px; border-radius: 5px; font-weight: 700; }
.vtick { display: inline-flex; align-items: center; }
/* 경과 시간은 메타 줄에서 가장 눈에 띄게 (버스 정보는 몇 분 만에 바뀐다) */
.ago { font-size: 12.5px; font-weight: 800; color: var(--navy); letter-spacing: -.2px; }
.old { padding: 1px 6px; border-radius: 5px; background: var(--surf2); color: var(--cap); font-size: 10.5px; font-weight: 700; }
/* 접힌 글 버튼은 말풍선과 같은 모양 */
.foldbtn { text-align: left; color: var(--sub); font-weight: 500; }
.foldhint { margin-left: 6px; font-size: 11px; color: var(--cap); }
.likerow { display: inline-flex; align-items: center; gap: 4px; }
.likebtn { display: inline-flex; align-items: center; gap: 5px; height: 26px; padding: 0 10px; border-radius: 999px;
  background: var(--surf); border: 1px solid var(--line2); color: var(--sub); font-size: 11.5px; font-weight: 700; }
.likebtn:hover:not(:disabled) { background: var(--surf2); }
.likebtn:disabled { cursor: default; }
.likebtn.on { background: var(--surf2); color: var(--primary); border-color: var(--surf2); }
.likebtn .num { color: var(--primary); }
.mycount { font-size: 11.5px; color: var(--cap); gap: 6px; }
/* 내 글 지우기 — 눈에 띄지 않게 작은 글자, 확인 단계에서만 빨간 글자 */
.delbtn { font-size: 11.5px; font-weight: 700; color: var(--sub); }
.delbtn:hover { color: var(--navy); }
.delbtn.warn { color: var(--danger); }
.delq { font-size: 11.5px; color: var(--sub); }
.mycount .num { color: var(--primary); }
</style>
