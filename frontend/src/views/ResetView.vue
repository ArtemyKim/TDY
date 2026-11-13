<!-- 비밀번호 찾기 — 프로토타입 V.reset: 3단계(본인 확인 → 메일 확인 → 새 비밀번호). 메일 링크(/reset?token=)로 들어오면 3단계부터 (FR-08, NFR-03) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import TdyInput from '@/components/common/TdyInput.vue'
import StepIndicator from '@/components/common/StepIndicator.vue'
import { requestPasswordReset, confirmPasswordReset } from '@/api/auth'
import { useToast } from '@/composables/useToast'

const router = useRouter()
const route = useRoute()
const { toast } = useToast()

const step = ref(1)
const id = ref('')
const email = ref('')
const token = ref('') // 메일 링크의 token (메일 서버가 없으면 서버 로그에 찍힌 토큰을 붙여 넣는다)
const pw = ref('')
const pw2 = ref('')
const busy = ref(false)
const big = 'height:56px;border-radius:14px;font-size:16px'
const desc = computed(() =>
  step.value === 1 ? ['가입할 때 쓴 아이디와 이메일을 입력하면', '비밀번호 재설정 링크를 보내드려요.'] : step.value === 2 ? ['메일함에서 TDY이 보낸 링크를 눌러주세요.', '링크는 30분 동안만 유효해요.'] : ['새 비밀번호를 정해주세요.', ''],
)

onMounted(() => {
  if (route.query.token) {
    token.value = String(route.query.token)
    step.value = 3
  }
})
async function submit() {
  if (step.value === 1) {
    const a = id.value.trim()
    const b = email.value.trim()
    if (!a || !b) return toast('아이디와 이메일을 입력해 주세요')
    if (!b.includes('@')) return toast('이메일 형식을 확인해 주세요')
    busy.value = true
    try {
      await requestPasswordReset({ loginId: a, email: b })
      toast('재설정 링크를 보냈어요')
      step.value = 2
    } catch (e) {
      toast(e?.code === 'USER_NOT_FOUND' ? '일치하는 계정을 찾지 못했어요' : e?.message || '요청에 실패했어요')
    } finally {
      busy.value = false
    }
  } else if (step.value === 2) {
    if (!token.value.trim()) return toast('메일에 적힌 토큰을 입력해 주세요')
    step.value = 3
  } else {
    if (!pw.value || /\s/.test(pw.value)) return toast('비밀번호를 입력해 주세요')
    if (pw.value !== pw2.value) return toast('두 비밀번호가 달라요')
    busy.value = true
    try {
      await confirmPasswordReset({ token: token.value.trim(), newPassword: pw.value })
      toast('비밀번호를 바꿨어요. 다시 로그인해 주세요')
      router.replace('/login')
    } catch (e) {
      toast(e?.code === 'TOKEN_EXPIRED' ? '링크가 만료됐어요. 처음부터 다시 진행해 주세요' : e?.message || '변경에 실패했어요')
    } finally {
      busy.value = false
    }
  }
}
</script>

<template>
  <div class="scr" style="padding:var(--safe-top) 24px calc(32px + var(--safe-bottom))">
    <div class="row" style="gap:4px;height:48px">
      <button class="iconbtn ml" aria-label="뒤로 가기" @click="router.push('/login')"><Icon name="back" /></button>
      <h1 style="font-size:22px;font-weight:800;letter-spacing:-.4px">비밀번호 찾기</h1>
    </div>
    <p style="margin:16px 0 0;font-size:14px;color:var(--sub);line-height:1.5">{{ desc[0] }}<br v-if="desc[1]" />{{ desc[1] }}</p>
    <StepIndicator :steps="['본인 확인', '메일 확인', '새 비밀번호']" :current="step" style="margin-top:24px" />
    <form class="col" style="margin-top:28px;gap:16px" @submit.prevent="submit">
      <template v-if="step === 1">
        <TdyInput id="rp-id" v-model="id" label="아이디" placeholder="아이디 입력" :input-style="big" />
        <TdyInput id="rp-email" v-model="email" label="이메일" type="email" placeholder="가입한 이메일" :input-style="big" />
        <button type="submit" class="btn p" :disabled="busy" style="margin-top:8px;height:56px;border-radius:16px;font-size:16px">재설정 링크 보내기</button>
      </template>
      <template v-else-if="step === 2">
        <div class="col" style="padding:18px;border-radius:16px;background:var(--surf);gap:6px;align-items:center;text-align:center">
          <span style="font-size:32px">✉</span>
          <span style="font-size:14px;font-weight:700">메일을 보냈어요</span>
          <span class="hint">받은편지함이 비어 있다면 스팸함도 확인해 주세요</span>
        </div>
        <TdyInput id="rp-token" v-model="token" label="재설정 토큰" placeholder="메일 링크의 token= 뒷부분" :input-style="big">
          <span class="hint">링크를 누르면 자동으로 채워져요. 메일 서버가 없는 개발 환경에서는 백엔드 로그의 토큰을 붙여 넣으세요.</span>
        </TdyInput>
        <button type="submit" class="btn p" style="height:56px;border-radius:16px;font-size:16px">메일의 링크를 눌렀어요</button>
      </template>
      <template v-else>
        <TdyInput id="rp-new" v-model="pw" label="새 비밀번호" type="password" placeholder="비밀번호 입력" :input-style="big" autocomplete="new-password" />
        <TdyInput id="rp-new2" v-model="pw2" label="새 비밀번호 확인" type="password" placeholder="한 번 더 입력" :input-style="big" autocomplete="new-password" />
        <button type="submit" class="btn p" :disabled="busy" style="margin-top:8px;height:56px;border-radius:16px;font-size:16px">비밀번호 변경</button>
      </template>
    </form>
    <div style="margin-top:20px;padding:12px 14px;border-radius:12px;background:var(--surf);display:flex;gap:10px;align-items:flex-start">
      <Icon name="lock" /><span style="font-size:12px;color:var(--sub);line-height:1.5">링크는 30분 동안만 유효하고 한 번 쓰면 만료돼요. 비밀번호는 해시로만 저장돼 TDY도 원문을 알 수 없어요. (NFR-03)</span>
    </div>
    <div style="margin-top:auto;text-align:center;font-size:13px;color:var(--sub)">기억났어요? <button type="button" style="font-weight:700;color:var(--primary)" @click="router.push('/login')">로그인</button></div>
  </div>
</template>
