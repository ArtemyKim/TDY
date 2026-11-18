<!-- 메신저 입력 — 종류 칩 + 입력(비회원/100m 밖 비활성 + 안내 placeholder) + 보내기/로그인 버튼 + 하단 안내.
     엔터로 전송(form submit), 전송 후 입력창 비움. 바깥 여백·구분선은 부모(MessengerView .chat-form)가 가진다 (API.md §12)
     입력 중인 글은 부모가 들고 있다(v-model:text) — 원탭 문구를 눌러 넣을 수 있어야 하기 때문

     종류 칩: 직접 쓴 글은 서버가 종류를 알 수 없으므로 쓴 사람이 고른다 — 고른 종류가 **유효시간**을 정한다
     ("정류장에 사람 별로 없어요" 가 24시간 멀쩡해 보이면 안 된다). 일반글 / 정보글 둘뿐이고 목록은 서버가 준다.
     종류를 바꿔도 자유글 제한은 피할 수 없다 (서버가 "직접 쓴 글인가" 로 따로 본다) -->
<script setup>
import { ref, computed } from 'vue'
const props = defineProps({
  canWrite: { type: Boolean, default: false },
  loggedIn: { type: Boolean, default: false },
  sending: { type: Boolean, default: false },
  placeholder: { type: String, default: '' },
  note: { type: String, default: '' },
  maxlength: { type: Number, default: 200 }, // 서버 tdy.chat.max-length 와 같은 값
  /** 고를 수 있는 종류 [{ kind, label, validMin }] — 첫 번째가 기본값 */
  kinds: { type: Array, default: () => [] },
  /** 지금 고른 종류 (kind 문자열) */
  kind: { type: String, default: 'FREE' },
  /** 입력 중인 글 — 원탭 문구를 눌러 넣을 수 있게 부모가 들고 있는다 (v-model:text) */
  text: { type: String, default: '' },
})
const emit = defineEmits(['send', 'login', 'update:kind', 'update:text'])

const draft = computed({
  get: () => props.text,
  set: (v) => emit('update:text', v),
})

/** 고른 종류의 유효시간 안내 — "10분 뒤 '지난 정보'가 돼요" */
const picked = computed(() => props.kinds.find((k) => k.kind === props.kind) || null)
const validText = computed(() => {
  const v = picked.value?.validMin
  if (!v || v >= 60) return ''
  return `${v}분 뒤 “지난 정보”가 돼요`
})
const inputEl = ref(null)
function submit() {
  if (!props.canWrite || props.sending) return
  const v = draft.value.trim()
  if (!v) return
  emit('send', v)
  draft.value = ''
  inputEl.value?.focus()
}
/** 원탭 문구를 넣은 뒤 부모가 커서를 입력창으로 옮긴다 */
defineExpose({ focus: () => inputEl.value?.focus() })
</script>

<template>
  <form class="col" style="gap:7px" @submit.prevent="submit">
    <!-- 직접 쓸 때 종류 (유효시간을 정한다) -->
    <div v-if="kinds.length" class="kinds" role="group" aria-label="글 종류">
      <span class="klabel">종류</span>
      <button
        v-for="k in kinds"
        :key="k.kind"
        type="button"
        class="kind"
        :class="{ on: k.kind === kind }"
        :disabled="!canWrite"
        :title="k.validMin < 60 ? `${k.validMin}분 뒤 지난 정보로 바뀌어요` : '유효시간 없이 24시간 보관돼요'"
        @click="emit('update:kind', k.kind)"
      >{{ k.label }}</button>
      <span v-if="validText" class="kvalid">{{ validText }}</span>
    </div>
    <div class="row" style="gap:8px">
      <input
        ref="inputEl"
        v-model="draft"
        class="inp"
        :disabled="!canWrite || sending"
        :placeholder="placeholder"
        autocomplete="off"
        :maxlength="maxlength"
        style="flex:1;height:46px;font-size:14px"
        :style="`background:${canWrite ? '#fff' : '#F7F7F7'}`"
      />
      <button v-if="!loggedIn" type="button" class="btn p" style="width:auto;height:46px;padding:0 14px;border-radius:12px;font-size:13px" @click="$emit('login')">로그인</button>
      <button v-else type="submit" class="btn" :class="canWrite ? 'p' : 's'" :disabled="!canWrite || sending" style="width:auto;height:46px;padding:0 16px;border-radius:12px;font-size:13px" :style="canWrite ? '' : 'color:#66769A'">보내기</button>
    </div>
    <span style="font-size:11px;color:var(--cap);line-height:1.45">{{ note }}</span>
  </form>
</template>

<style scoped>
.kinds { display: flex; align-items: center; gap: 6px; overflow-x: auto; scrollbar-width: none; }
.kinds::-webkit-scrollbar { display: none; }
.klabel { flex-shrink: 0; font-size: 11px; font-weight: 700; color: var(--cap); }
.kind { flex-shrink: 0; height: 26px; padding: 0 10px; border-radius: 999px; background: #fff; border: 1px solid var(--line);
  color: var(--sub); font-size: 11.5px; font-weight: 700; white-space: nowrap; }
.kind:hover:not(:disabled) { background: var(--surf); }
.kind.on { background: var(--surf2); border-color: var(--surf2); color: var(--primary); }
.kind:disabled { opacity: .5; cursor: not-allowed; }
.kvalid { flex-shrink: 0; font-size: 11px; color: var(--primary); font-weight: 700; }
</style>
