<!-- 데스크톱 좌측 내비게이션 레일 — 폰의 햄버거 드로어를 대신한다. 로고, 주요 화면 링크(현재 화면 강조), 하단에 로그인/사용자·설정.
     "내 루틴"에는 오늘 이례상황이 걸린 루틴 수 배지 (SideDrawer 와 같은 기준) -->
<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useRoutineStore } from '@/stores/routine'
import { useUiStore } from '@/stores/ui'
import Icon from '@/components/common/Icon.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const routines = useRoutineStore()
const ui = useUiStore()

const incidentRoutineCount = computed(() => (auth.isLoggedIn ? routines.list.filter((r) => r.incidents?.length).length : 0))

/** 상단 메뉴: [경로, 아이콘, 라벨, 활성 판정 접두어들] */
const items = computed(() => [
  { to: '/', icon: 'search', label: '검색', match: ['/', '/stops', '/stations', '/place', '/routes'] },
  { to: '/directions', icon: 'route', label: '길찾기', match: ['/directions', '/transit'] },
  { to: '/chat', icon: 'chat', label: '메신저', match: ['/chat'] }, // 내 주변 100m 정류장 익명 메신저
  { to: '/routines', icon: 'clock', label: '내 루틴', match: ['/routines', '/notification'], badge: incidentRoutineCount.value },
  { to: '/schedules', icon: 'cal', label: '스케줄러', match: ['/schedules'] },
  { to: '/favorites', icon: 'star', label: '즐겨찾기', match: ['/favorites'] },
])
function isActive(it) {
  const p = route.path
  return it.match.some((m) => (m === '/' ? p === '/' : p === m || p.startsWith(m + '/')))
}
function go(it) {
  if (it.to === '/routines' && !auth.isLoggedIn) return router.push('/login?next=/routines')
  if (it.to === '/favorites' && !auth.isLoggedIn) return router.push('/login?next=/favorites')
  if (it.to === '/schedules' && !auth.isLoggedIn) return router.push('/login?next=/schedules')
  router.push(it.to)
}
/** 사용자 버튼: 바로 로그아웃하지 않고 확인 창을 띄운다 (실제 로그아웃은 LogoutConfirm.vue) */
function logout() {
  ui.askLogout()
}
</script>

<template>
  <nav class="rail" aria-label="주요 메뉴">
    <router-link to="/" class="brand" aria-label="TDY 탈때야 홈">
      <img src="/brand/tdy-icon.png" alt="" width="36" height="36" />
      <span class="brand-t"><b>TDY</b><small>탈때야</small></span>
    </router-link>

    <div class="items">
      <button v-for="it in items" :key="it.to" type="button" class="item" :class="{ on: isActive(it) }" :aria-current="isActive(it) ? 'page' : undefined" @click="go(it)">
        <span class="ic"><Icon :name="it.icon" :color="isActive(it) ? '#fff' : '#10294E'" :size="22" /></span>
        <span class="lbl">{{ it.label }}</span>
        <span v-if="it.badge" class="badge" :title="`이례상황이 걸린 루틴 ${it.badge}개`">{{ it.badge }}</span>
      </button>
    </div>

    <div class="bottom">
      <button type="button" class="item" :class="{ on: route.path === '/settings' }" @click="router.push('/settings')">
        <span class="ic"><Icon name="gear" :color="route.path === '/settings' ? '#fff' : '#10294E'" :size="22" /></span><span class="lbl">설정</span>
      </button>
      <button v-if="auth.isLoggedIn" type="button" class="item user" :title="`${auth.nickname}님 · 로그아웃`" @click="logout">
        <span class="ic avatar"><Icon name="user" color="#4472B8" :size="20" /></span><span class="lbl ellipsis">{{ auth.nickname }}</span>
      </button>
      <button v-else type="button" class="item" :class="{ on: route.path === '/login' }" @click="router.push('/login')">
        <span class="ic"><Icon name="login" :color="route.path === '/login' ? '#fff' : '#10294E'" :size="22" /></span><span class="lbl">로그인</span>
      </button>
    </div>
  </nav>
</template>

<style scoped>
.rail { width: var(--rail-w); flex-shrink: 0; height: 100%; display: flex; flex-direction: column; gap: 8px; padding: 16px 10px 14px; background: #fff; border-right: 1px solid var(--line2); z-index: 20; }
.brand { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 4px 0 14px; border-bottom: 1px solid var(--line2); color: inherit; }
.brand img { border-radius: 10px; box-shadow: 0 2px 8px rgba(16,41,78,.18); }
.brand-t { display: flex; flex-direction: column; align-items: center; line-height: 1.1; }
.brand-t b { font-size: 14px; font-weight: 800; color: var(--primary); letter-spacing: -.3px; }
.brand-t small { font-size: 10px; color: var(--sub); }
.items { display: flex; flex-direction: column; gap: 4px; }
.bottom { margin-top: auto; display: flex; flex-direction: column; gap: 4px; }
.item { position: relative; display: flex; flex-direction: column; align-items: center; gap: 4px; width: 100%; padding: 8px 2px 7px; border-radius: 14px; color: var(--navy); transition: background .12s ease; }
.item:hover { background: var(--surf); }
.item .ic { width: 44px; height: 36px; border-radius: 12px; display: flex; align-items: center; justify-content: center; transition: background .12s ease; }
.item.on .ic { background: var(--primary); }
.item .lbl { font-size: 11px; font-weight: 700; max-width: 100%; }
.item.on .lbl { color: var(--primary); }
.item .avatar { background: var(--surf2); border-radius: 50%; width: 36px; }
.badge { position: absolute; top: 4px; right: 8px; min-width: 18px; height: 18px; padding: 0 5px; border-radius: 999px; background: var(--danger); color: #fff; font-size: 11px; font-weight: 800; display: flex; align-items: center; justify-content: center; }
/* 세로가 짧은 화면 (노트북 + 윈도우 배율 150~200%): 원래 크기는 세로 725px 부터 아래 버튼(설정·로그인)이 잘린다 → 간격을 줄이고, 더 짧으면 글자를 숨긴다
   (메뉴가 6개로 늘어 기준을 올렸다. 메뉴를 더 늘리면 이 두 기준도 다시 재야 한다) */
@media (max-height: 730px) {
  .rail { gap: 6px; padding: 10px 10px 8px; }
  .brand { padding: 2px 0 8px; }
  .brand-t small { display: none; }
  .item { gap: 2px; padding: 4px 2px 3px; }
  .item .ic { height: 30px; }
}
@media (max-height: 570px) {
  .brand-t, .item .lbl { display: none; }
}
</style>
