<!-- 로그인 — 프로토타입 V.login: 버스 아이콘, 안내 문구, 아이디/비밀번호(56px), 오류 배지, 비밀번호 찾기, 회원가입 링크. 성공 시 next 로 복귀 (FR-08) -->
<script setup>
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import TdyInput from '@/components/common/TdyInput.vue'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const { toast } = useToast()

const id = ref('')
const pw = ref('')
const err = ref('')
const busy = ref(false)
const big = 'height:56px;border-radius:14px;font-size:16px'

/** 로그인 후 돌아갈 곳: ?next= (없으면 지도 메인). 로그인·가입·찾기 화면으로는 돌아가지 않는다 */
function nextPath() {
  const n = String(route.query.next || '')
  if (!n || /^\/(login|signup|reset)/.test(n)) return '/'
  return n
}
async function submit() {
  if (!id.value.trim() || !pw.value) {
    err.value = '아이디와 비밀번호를 모두 입력해 주세요'
    return
  }
  busy.value = true
  try {
    const user = await auth.login(id.value.trim(), pw.value)
    toast(`${user.nickname}님, 환영해요`)
    router.replace(nextPath())
  } catch (e) {
    err.value = e?.code === 'INVALID_CREDENTIALS' ? '아이디 또는 비밀번호가 올바르지 않아요' : e?.message || '로그인에 실패했어요'
  } finally {
    busy.value = false
  }
}
function goWithNext(path) {
  router.push({ path, query: route.query.next ? { next: route.query.next } : {} })
}
</script>

<template>
  <div class="scr" style="padding:var(--safe-top) 24px calc(32px + var(--safe-bottom))">
    <div class="row" style="height:48px"><button class="iconbtn ml" aria-label="뒤로 가기" @click="router.push('/')"><Icon name="back" /></button></div>
    <div class="col" style="margin-top:48px;gap:10px">
      <span style="width:52px;height:52px;border-radius:16px;background:var(--primary);display:flex;align-items:center;justify-content:center"><Icon name="bus" color="#fff" :size="28" /></span>
      <p style="font-size:14px;color:var(--sub)">로그인 없이도 노선·좌석 조회는 가능해요.<br />루틴 알림, 즐겨찾기, 메신저 글쓰기에는 로그인이 필요해요.</p>
    </div>
    <form class="col" style="margin-top:40px;gap:16px" @submit.prevent="submit">
      <TdyInput id="login-id" v-model="id" label="아이디" placeholder="아이디 입력" :error="!!err" :input-style="big" @update:model-value="err = ''" />
      <TdyInput id="login-pw" v-model="pw" label="비밀번호" type="password" placeholder="비밀번호 입력" :error="!!err" :input-style="big" autocomplete="current-password" @update:model-value="err = ''" />
      <div v-if="err" class="errnote">{{ err }}</div>
      <div style="display:flex;justify-content:flex-end"><button type="button" style="font-size:13px;font-weight:500;color:var(--primary)" @click="goWithNext('/reset')">비밀번호를 잊으셨나요?</button></div>
      <button type="submit" class="btn p" :disabled="busy" style="margin-top:8px;height:56px;border-radius:16px;font-size:16px">{{ busy ? '로그인 중…' : '로그인' }}</button>
    </form>
    <div style="margin-top:auto;text-align:center;font-size:13px;color:var(--sub)">아직 계정이 없나요? <button type="button" style="font-weight:700;color:var(--primary)" @click="goWithNext('/signup')">회원가입</button></div>
  </div>
</template>
