<!-- 로그아웃 확인 창 — 로그아웃 버튼(왼쪽 메뉴·설정·드로어)을 누르면 바로 로그아웃하지 않고 한 번 묻는다 (FR-08).
     ui.askLogout() 으로 열고, "로그아웃"을 눌러야 실제로 로그아웃한다. 바깥을 누르거나 Esc·취소면 그대로 닫는다.
     로그아웃 처리(토큰·루틴·즐겨찾기 비우기 → 홈으로)는 세 곳에 흩어져 있던 것을 여기 한 곳으로 모았다 -->
<script setup>
import { ref, watch, nextTick, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { useUiStore } from '@/stores/ui'
import { useAuthStore } from '@/stores/auth'
import { useRoutineStore } from '@/stores/routine'
import { useFavoriteStore } from '@/stores/favorite'
import { useToast } from '@/composables/useToast'

const ui = useUiStore()
const auth = useAuthStore()
const routines = useRoutineStore()
const favorites = useFavoriteStore()
const router = useRouter()
const { toast } = useToast()

const cancelBtn = ref(null)

function close() {
  ui.logoutConfirmOpen = false
}
function confirm() {
  auth.logout()
  routines.clear()
  favorites.clear()
  ui.closeDrawer()
  close()
  toast('로그아웃했어요')
  router.replace('/')
}
function onKey(e) {
  if (e.key === 'Escape') close()
}

// 열릴 때: Esc 로 닫을 수 있게 하고, 실수로 Enter 를 눌러도 로그아웃되지 않게 "취소"에 초점을 둔다
watch(() => ui.logoutConfirmOpen, async (open) => {
  if (open) {
    document.addEventListener('keydown', onKey)
    await nextTick()
    cancelBtn.value?.focus()
  } else {
    document.removeEventListener('keydown', onKey)
  }
})
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <template v-if="ui.logoutConfirmOpen">
    <button type="button" class="lo-scrim" aria-label="닫기" @click="close"></button>
    <div class="lo-card" role="alertdialog" aria-modal="true" aria-labelledby="lo-title" aria-describedby="lo-desc">
      <b id="lo-title">로그아웃할까요?</b>
      <span id="lo-desc">{{ auth.nickname ? `${auth.nickname}님, ` : '' }}다시 로그인하면 루틴과 즐겨찾기를 그대로 볼 수 있어요.</span>
      <div class="lo-btns">
        <button ref="cancelBtn" type="button" class="btn s" @click="close">취소</button>
        <button type="button" class="btn p" @click="confirm">로그아웃</button>
      </div>
    </div>
  </template>
</template>

<style scoped>
.lo-scrim { position: fixed; inset: 0; z-index: 70; background: rgba(16,41,78,.45); border: 0; }
.lo-card { position: fixed; left: 50%; top: 50%; transform: translate(-50%, -50%); z-index: 71; width: min(340px, calc(100% - 48px)); display: flex; flex-direction: column; gap: 8px; padding: 22px 20px 18px; border-radius: 20px; background: #fff; box-shadow: 0 16px 48px rgba(16,41,78,.3); color: var(--navy); }
.lo-card b { font-size: 17px; font-weight: 800; letter-spacing: -.3px; }
.lo-card span { font-size: 13px; line-height: 1.5; color: var(--sub); }
.lo-btns { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; margin-top: 10px; }
.lo-btns .btn { height: 46px; }
</style>
