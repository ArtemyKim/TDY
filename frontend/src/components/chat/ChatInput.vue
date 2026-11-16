<!-- 메신저 입력 — 입력(비회원/100m 밖 비활성 + 안내 placeholder) + 보내기/로그인 버튼 + 하단 안내.
     엔터로 전송(form submit), 전송 후 입력창 비움. 바깥 여백·구분선은 부모(MessengerView .chat-form)가 가진다 (API.md §12) -->
<script setup>
import { ref } from 'vue'
const props = defineProps({
  canWrite: { type: Boolean, default: false },
  loggedIn: { type: Boolean, default: false },
  sending: { type: Boolean, default: false },
  placeholder: { type: String, default: '' },
  note: { type: String, default: '' },
  maxlength: { type: Number, default: 200 }, // 서버 tdy.chat.max-length 와 같은 값
})
const emit = defineEmits(['send', 'login'])
const draft = ref('')
const inputEl = ref(null)
function submit() {
  if (!props.canWrite || props.sending) return
  const v = draft.value.trim()
  if (!v) return
  emit('send', v)
  draft.value = ''
  inputEl.value?.focus()
}
</script>

<template>
  <form class="col" style="gap:7px" @submit.prevent="submit">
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
