<!-- 메신저 입력 — 프로토타입 msgForm: 입력(비회원/100m 밖 비활성 + 안내 placeholder) + 보내기/로그인 버튼 + 하단 안내 (API.md §12) -->
<script setup>
import { ref } from 'vue'
const props = defineProps({
  canWrite: { type: Boolean, default: false },
  loggedIn: { type: Boolean, default: false },
  placeholder: { type: String, default: '' },
  note: { type: String, default: '' },
})
const emit = defineEmits(['send', 'login'])
const draft = ref('')
const inputEl = ref(null)
function submit() {
  if (!props.canWrite) return
  const v = draft.value.trim()
  if (!v) return
  emit('send', v)
  draft.value = ''
  inputEl.value?.focus()
}
</script>

<template>
  <form class="col" style="flex-shrink:0;background:#fff;border-top:1px solid var(--line2);padding:10px 16px calc(28px + var(--safe-bottom));gap:8px" @submit.prevent="submit">
    <div class="row" style="gap:8px">
      <input ref="inputEl" v-model="draft" class="inp" :disabled="!canWrite" :placeholder="placeholder" autocomplete="off" maxlength="200" style="flex:1;height:46px;font-size:14px" :style="`background:${canWrite ? '#fff' : '#F7F7F7'}`" />
      <button v-if="!loggedIn" type="button" class="btn p" style="width:auto;height:46px;padding:0 14px;border-radius:12px;font-size:13px" @click="$emit('login')">로그인</button>
      <button v-else type="submit" class="btn" :class="canWrite ? 'p' : 's'" :disabled="!canWrite" style="width:auto;height:46px;padding:0 16px;border-radius:12px;font-size:13px" :style="canWrite ? '' : 'color:#66769A'">보내기</button>
    </div>
    <span style="font-size:11px;color:var(--cap)">{{ note }}</span>
  </form>
</template>
