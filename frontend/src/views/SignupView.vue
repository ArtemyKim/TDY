<!-- 회원가입 — 프로토타입 V.signup 간소화: 아이디+중복 확인(/auth/check-id), 비밀번호(공백 없이 입력만)·확인, 이메일, 닉네임, 가입 즉시 로그인. 약관 블록·규칙 칩은 제거 (FR-08) -->
<script setup>
import { ref, computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import TdyInput from '@/components/common/TdyInput.vue'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'
import { checkId } from '@/api/auth'
import { idOk, emailOk } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const { toast } = useToast()

const g = ref({ id: '', pw: '', pw2: '', email: '', nick: '' })
const idChecked = ref(false)
const emailTouched = ref(false)
const busy = ref(false)
const pwMismatch = computed(() => !!g.value.pw2 && g.value.pw !== g.value.pw2)
const emailBad = computed(() => emailTouched.value && !!g.value.email && !g.value.email.includes('@'))

async function dupCheck() {
  const id = g.value.id.trim()
  if (!idOk(id)) return toast('아이디는 영문·숫자 4~16자예요')
  try {
    const res = await checkId(id)
    if (res.available) {
      idChecked.value = true
      toast('사용할 수 있는 아이디예요')
    } else toast('이미 사용 중인 아이디예요')
  } catch (e) {
    toast(e?.message || '중복 확인에 실패했어요')
  }
}
async function submit() {
  const v = g.value
  if (!idChecked.value) return toast('아이디 중복 확인을 해 주세요')
  if (!v.pw || /\s/.test(v.pw)) return toast('비밀번호를 입력해 주세요') // 공백 없이 비어 있지만 않으면 된다
  if (v.pw !== v.pw2) return toast('비밀번호 확인이 달라요')
  if (!emailOk(v.email)) return toast('이메일을 정확히 입력해 주세요')
  if (!v.nick.trim()) return toast('닉네임을 입력해 주세요')
  if (v.nick.trim().length < 2 || v.nick.trim().length > 10) return toast('닉네임은 2~10자로 입력해 주세요')
  busy.value = true
  try {
    const user = await auth.signup({ loginId: v.id.trim(), password: v.pw, email: v.email.trim(), nickname: v.nick.trim(), agreeLocation: false })
    toast(`가입 완료! ${user.nickname}님 환영해요`)
    const n = String(route.query.next || '')
    router.replace(n && !/^\/(login|signup|reset)/.test(n) ? n : '/')
  } catch (e) {
    toast(e?.code === 'DUPLICATE_LOGIN_ID' ? '이미 사용 중인 아이디예요' : e?.message || '가입에 실패했어요')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="scr" style="padding:var(--safe-top) 24px calc(28px + var(--safe-bottom))">
    <div class="row" style="gap:4px;height:48px">
      <button class="iconbtn ml" aria-label="뒤로 가기" @click="router.push('/login')"><Icon name="back" /></button>
      <h1 style="font-size:22px;font-weight:800;letter-spacing:-.4px">회원가입</h1>
    </div>
    <p style="margin:16px 0 0;font-size:14px;color:var(--sub);line-height:1.5">계정을 만들면 루틴과 즐겨찾기가<br />기기 간에 안전하게 동기화돼요.</p>
    <form class="scroll col" style="margin-top:28px;gap:14px" @submit.prevent="submit">
      <div class="field">
        <label for="su-id">아이디</label>
        <div style="display:flex;gap:8px">
          <input id="su-id" v-model="g.id" class="inp" placeholder="영문·숫자 4~16자" autocomplete="off" style="flex:1;min-width:0" @input="idChecked = false" />
          <button type="button" class="dup" :class="{ ok: idChecked }" @click="dupCheck">{{ idChecked ? '사용 가능' : '중복 확인' }}</button>
        </div>
      </div>
      <TdyInput id="su-pw" v-model="g.pw" label="비밀번호" type="password" placeholder="비밀번호 입력" autocomplete="new-password" />
      <TdyInput id="su-pw2" v-model="g.pw2" label="비밀번호 확인" type="password" placeholder="비밀번호를 한 번 더 입력" autocomplete="new-password" :error="pwMismatch ? '비밀번호가 서로 달라요' : false" />
      <TdyInput id="su-email" v-model="g.email" type="text" inputmode="email" placeholder="example@email.com" :error="emailBad ? '이메일 형식을 확인해 주세요' : false" @blur="emailTouched = true">
        <template #label>이메일 <span style="font-weight:400;color:var(--sub)">· 비밀번호 찾기에 사용</span></template>
      </TdyInput>
      <TdyInput id="su-nick" v-model="g.nick" label="닉네임" placeholder="앱에서 표시될 이름" />
      <button type="submit" class="btn p" :disabled="busy" style="margin-top:4px">{{ busy ? '가입 중…' : '가입하기' }}</button>
    </form>
    <div style="flex-shrink:0;margin-top:14px;text-align:center;font-size:13px;color:var(--sub)">이미 계정이 있나요? <button type="button" style="font-weight:700;color:var(--primary)" @click="router.push('/login')">로그인</button></div>
  </div>
</template>

<style scoped>
/* 중복 확인 버튼: 기본 primary 외곽선, 확인되면 ok-soft */
.dup { height: 52px; padding: 0 14px; border: 1.5px solid var(--primary); border-radius: 12px; background: #fff; color: var(--primary); font-size: 13px; font-weight: 700; white-space: nowrap; }
.dup.ok { border-color: var(--ok); background: var(--ok-soft); color: var(--navy); }
</style>
