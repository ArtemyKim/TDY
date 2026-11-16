<!-- 설정 — 프로토타입 V.settings: 계정(닉네임 인라인 변경, 아이디, 비밀번호 변경 폼), 알림 토글 3개(PATCH /users/me/settings), 위치 권한 상태, 예측 안내, 로그아웃·회원탈퇴 확인 (FR-08, NFR-07) -->
<script setup>
import { ref, computed, onMounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import TopBar from '@/components/common/TopBar.vue'
import Icon from '@/components/common/Icon.vue'
import TdyToggle from '@/components/common/TdyToggle.vue'
import Pill from '@/components/common/Pill.vue'
import { useAuthStore } from '@/stores/auth'
import { useRoutineStore } from '@/stores/routine'
import { useFavoriteStore } from '@/stores/favorite'
import { useUiStore } from '@/stores/ui'
import { useToast } from '@/composables/useToast'
import { usePush } from '@/composables/usePush'
import { useGeolocation } from '@/composables/useGeolocation'
import * as userApi from '@/api/user'

const router = useRouter()
const auth = useAuthStore()
const routines = useRoutineStore()
const favorites = useFavoriteStore()
const ui = useUiStore()
const { toast } = useToast()
const push = usePush()
const geo = useGeolocation()

const L = computed(() => auth.isLoggedIn)
const st = computed(() => auth.settings)

/* ---------- 닉네임 ---------- */
const nickEdit = ref(false)
const nickDraft = ref('')
const nickEl = ref(null)
function startNick() {
  nickDraft.value = auth.nickname
  nickEdit.value = true
  nextTick(() => nickEl.value?.focus())
}
async function saveNick() {
  const v = nickDraft.value.trim()
  if (v.length < 2 || v.length > 10) return toast('닉네임은 2~10자로 입력해 주세요')
  try {
    await auth.updateNickname(v)
    nickEdit.value = false
    toast('닉네임을 바꿨어요')
  } catch (e) {
    toast(e?.message || '닉네임 변경에 실패했어요')
  }
}

/* ---------- 비밀번호 ---------- */
const pwMode = ref(false)
const pw = ref({ cur: '', n1: '', n2: '' })
const pwEl = ref(null)
function startPw() {
  pw.value = { cur: '', n1: '', n2: '' }
  pwMode.value = true
  nextTick(() => pwEl.value?.focus())
}
async function savePw() {
  const w = pw.value
  if (!w.cur) return toast('현재 비밀번호를 입력해 주세요')
  if (!w.n1 || /\s/.test(w.n1)) return toast('비밀번호를 입력해 주세요')
  if (w.n1 !== w.n2) return toast('새 비밀번호 확인이 달라요')
  if (w.n1 === w.cur) return toast('현재 비밀번호와 달라야 해요')
  try {
    await userApi.updatePassword(w.cur, w.n1)
    pwMode.value = false
    toast('비밀번호를 바꿨어요')
  } catch (e) {
    toast(e?.code === 'INVALID_CREDENTIALS' ? '현재 비밀번호가 올바르지 않아요' : e?.message || '변경에 실패했어요')
  }
}

/* ---------- 알림 토글 (3개) ---------- */
async function patch(partial, okText) {
  if (!L.value) return toast('로그인이 필요해요')
  try {
    await auth.updateSettings(partial)
    if (okText) toast(okText)
  } catch (e) {
    toast(e?.message || '설정 저장에 실패했어요')
  }
}
async function setPush(v) {
  if (v) {
    const ok = await push.subscribe() // 권한 요청 → 구독 → 서버 등록
    if (!ok && push.supported) toast(push.error.value || '푸시 구독에 실패했어요')
  } else {
    await push.unsubscribe()
  }
  await patch({ push: v }, v ? '푸시 알림을 켰어요' : '푸시 알림을 껐어요 · 루틴 알림도 오지 않아요')
}
const setDepart = (v) => patch({ departAlarm: v })
const setBoardAsk = (v) => patch({ boardingCheck: v })

/* ---------- 위치 권한 (Permissions API) ---------- */
const location = ref('prompt') // granted | denied | prompt
const locLabel = computed(() => ({ granted: '허용됨 · 항상', denied: '거부됨', prompt: '아직 안 물어봄' })[location.value])
async function readPermission() {
  try {
    const p = await navigator.permissions.query({ name: 'geolocation' })
    location.value = p.state
    p.onchange = () => (location.value = p.state)
  } catch (e) {
    location.value = 'prompt'
  }
}
async function askLocation() {
  if (location.value === 'granted') return toast('위치 권한이 이미 허용돼 있어요')
  if (location.value === 'denied') return toast('브라우저 설정에서 위치 권한을 허용해 주세요')
  await geo.locate() // 브라우저 권한 팝업
  readPermission()
}

/* ---------- 로그아웃 · 탈퇴 ---------- */
const confirmDelete = ref(false)
/** 바로 로그아웃하지 않고 확인 창을 띄운다 (실제 로그아웃은 LogoutConfirm.vue) */
function logout() {
  ui.askLogout()
}
async function deleteAccount() {
  try {
    await auth.deleteAccount()
    routines.clear()
    favorites.clear()
    confirmDelete.value = false
    toast('탈퇴 처리됐어요. 그동안 이용해 주셔서 고마워요')
    router.replace('/')
  } catch (e) {
    toast(e?.message || '탈퇴 처리에 실패했어요')
  }
}
onMounted(() => {
  readPermission()
  if (L.value) {
    push.refresh()
    if (!routines.loaded) routines.load().catch(() => {})
  }
})
</script>

<template>
  <div class="scr gray">
    <TopBar title="설정" back="/" />
    <div class="scroll col" style="gap:18px;padding:0 16px calc(32px + var(--safe-bottom))">
      <!-- 계정 -->
      <div v-if="L" class="sec">
        <span class="sec-title">계정</span>
        <div class="sec-box">
          <div v-if="nickEdit" class="col" style="gap:8px;padding:12px 16px;background:#fff">
            <label for="nickNew" style="font-size:12px;font-weight:700;color:var(--body)">닉네임</label>
            <div class="row" style="gap:8px">
              <input id="nickNew" ref="nickEl" v-model="nickDraft" class="inp" placeholder="2~10자" autocomplete="off" style="height:46px;flex:1" />
              <button type="button" class="btn p" style="width:auto;height:46px;padding:0 14px;border-radius:12px;font-size:13px" @click="saveNick">저장</button>
              <button type="button" class="btn s" style="width:auto;height:46px;padding:0 12px;border-radius:12px;font-size:13px" @click="nickEdit = false">취소</button>
            </div>
          </div>
          <button v-else type="button" class="rowbtn" @click="startNick">
            <span class="col" style="gap:2px;min-width:0"><span style="font-size:15px;font-weight:500">닉네임</span><span style="font-size:12px;color:var(--sub)">{{ auth.nickname }}</span></span>
            <span class="row" style="gap:6px;color:var(--primary);font-size:13px;font-weight:700">변경 <Icon name="chev" color="#4472B8" /></span>
          </button>
          <div class="divider"></div>
          <div class="rowbtn">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">아이디</span><span style="font-size:12px;color:var(--sub)">{{ auth.user?.loginId }}</span></span>
            <span style="font-size:12px;color:var(--cap)">변경 불가</span>
          </div>
          <div class="divider"></div>
          <form v-if="pwMode" class="col" style="gap:10px;padding:12px 16px;background:#fff" @submit.prevent="savePw">
            <div class="field"><label for="pwCur" style="font-size:12px">현재 비밀번호</label><input id="pwCur" ref="pwEl" v-model="pw.cur" class="inp" type="password" style="height:46px" autocomplete="current-password" /></div>
            <div class="field"><label for="pwN1" style="font-size:12px">새 비밀번호</label><input id="pwN1" v-model="pw.n1" class="inp" type="password" placeholder="비밀번호 입력" style="height:46px" autocomplete="new-password" /></div>
            <div class="field"><label for="pwN2" style="font-size:12px">새 비밀번호 확인</label><input id="pwN2" v-model="pw.n2" class="inp" type="password" style="height:46px" autocomplete="new-password" /></div>
            <div style="display:grid;grid-template-columns:1fr 2fr;gap:8px">
              <button type="button" class="btn s" style="height:46px" @click="pwMode = false">취소</button>
              <button type="submit" class="btn p" style="height:46px">비밀번호 변경</button>
            </div>
          </form>
          <button v-else type="button" class="rowbtn" @click="startPw">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">비밀번호 변경</span><span style="font-size:12px;color:var(--sub)">현재 비밀번호 확인 후 변경</span></span>
            <Icon name="chev" />
          </button>
        </div>
      </div>
      <div v-else class="col" style="padding:16px;border-radius:16px;background:#fff;box-shadow:var(--shadow-card);gap:10px">
        <span style="font-size:15px;font-weight:700">비회원으로 둘러보는 중</span>
        <span style="font-size:13px;color:var(--sub);line-height:1.5">로그인하면 닉네임·비밀번호를 관리하고 루틴 알림을 기기 간에 동기화할 수 있어요.</span>
        <button type="button" class="btn p" style="height:48px" @click="router.push('/login?next=/settings')">로그인 · 회원가입</button>
      </div>

      <!-- 알림 -->
      <div class="sec">
        <span class="sec-title">알림</span>
        <div class="sec-box">
          <div class="rowbtn">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">푸시 알림</span><span style="font-size:12px;color:var(--sub)">{{ st.push ? '잠금화면 위젯과 알림을 받아요' : '모든 알림이 꺼져 있어요' }}</span></span>
            <TdyToggle :model-value="!!st.push" label="푸시 알림" @update:model-value="setPush" />
          </div>
          <div class="divider"></div>
          <div class="rowbtn" :style="st.push ? '' : 'opacity:.45;pointer-events:none'">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">출발 알림</span><span style="font-size:12px;color:var(--sub)">루틴 알림 시각에 소리·진동</span></span>
            <TdyToggle :model-value="!!(st.departAlarm && st.push)" label="출발 알림" @update:model-value="setDepart" />
          </div>
          <div class="divider"></div>
          <div class="rowbtn" :style="st.push ? '' : 'opacity:.45;pointer-events:none'">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">탑승 확인 질문</span><span style="font-size:12px;color:var(--sub)">버스 도착 시 "타셨나요?" 알림 · 예측 학습에 사용</span></span>
            <TdyToggle :model-value="!!(st.boardingCheck && st.push)" label="탑승 확인 질문" @update:model-value="setBoardAsk" />
          </div>
        </div>
      </div>

      <!-- 위치 -->
      <div class="sec">
        <span class="sec-title">위치</span>
        <div class="sec-box">
          <button type="button" class="rowbtn" @click="askLocation">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">위치 권한</span><span style="font-size:12px;color:var(--sub)">{{ locLabel }}</span></span>
            <Pill :bg="location === 'granted' ? '#C0D4B6' : location === 'denied' ? '#FCD1D1' : '#DCE3F0'">{{ location === 'granted' ? '허용' : location === 'denied' ? '거부' : '대기' }}</Pill>
          </button>
          <div class="divider"></div>
          <div style="padding:10px 16px 12px;background:#fff;font-size:12px;color:var(--sub);line-height:1.5">
            지도에 내 위치 표시, 가까운 정류장 찾기, 메신저 글쓰기 범위(100m) 판정에 써요. 위치는 서버에 저장하지 않아요.
            <template v-if="location === 'denied'"><br /><b style="color:var(--navy)">브라우저 주소창의 자물쇠 아이콘 → 위치 → 허용</b>으로 바꿀 수 있어요.</template>
          </div>
        </div>
      </div>

      <!-- 정보 -->
      <div class="sec">
        <span class="sec-title">정보</span>
        <div class="sec-box">
          <button type="button" class="rowbtn" @click="router.push('/about/prediction')">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">예측은 어떻게 계산되나요</span><span style="font-size:12px;color:var(--sub)">현재 좌석·노선·정류장·시간대 기반 AI 추정</span></span>
            <Icon name="chev" />
          </button>
          <div class="divider"></div>
          <button type="button" class="rowbtn" @click="toast('약관 문서는 서비스 오픈 전에 연결돼요')">
            <span style="font-size:15px;font-weight:500">이용약관 · 개인정보 처리방침</span><Icon name="chev" />
          </button>
          <div class="divider"></div>
          <div class="rowbtn">
            <span class="col" style="gap:2px"><span style="font-size:15px;font-weight:500">버전</span><span style="font-size:12px;color:var(--sub)">TDY 0.2.0</span></span>
          </div>
        </div>
      </div>

      <div v-if="L" class="col" style="gap:10px;padding-top:4px">
        <button type="button" class="btn s" style="height:50px" @click="logout">로그아웃</button>
        <div v-if="confirmDelete" class="col" style="padding:14px 16px;border-radius:16px;background:var(--warn-soft);gap:10px">
          <span style="font-size:14px;font-weight:800">정말 탈퇴할까요?</span>
          <span style="font-size:13px;line-height:1.5">루틴 {{ routines.list.length }}개, 즐겨찾기, 메신저 글이 모두 삭제되고 되돌릴 수 없어요. 좌석 예측 학습에 쓰인 익명 데이터는 개인정보와 분리돼 남아요.</span>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px">
            <button type="button" class="btn" style="height:44px;background:#fff;color:var(--body)" @click="confirmDelete = false">취소</button>
            <button type="button" class="btn" style="height:44px;background:var(--navy);color:#fff" @click="deleteAccount">탈퇴하기</button>
          </div>
        </div>
        <button v-else type="button" style="height:44px;font-size:13px;color:var(--cap);text-decoration:underline" @click="confirmDelete = true">회원 탈퇴</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.sec { display: flex; flex-direction: column; gap: 6px; }
.sec-title { font-size: 12px; font-weight: 700; color: var(--sub); padding: 0 4px; }
.sec-box { display: flex; flex-direction: column; border-radius: 16px; overflow: hidden; background: #fff; box-shadow: var(--shadow-card); }
.rowbtn { display: flex; align-items: center; justify-content: space-between; gap: 12px; min-height: 56px; padding: 10px 16px; background: #fff; text-align: left; width: 100%; }
.divider { height: 1px; background: var(--surf); margin: 0 16px; }
</style>
