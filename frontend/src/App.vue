<!-- 루트 컴포넌트 — 데스크톱(PC 브라우저) 레이아웃: [좌측 내비 레일] [420px 패널] [지도 스테이지]
     · 지도(MapView)는 항상 떠 있고(스테이지), 홈·검색·경로·정류장·루틴·스케줄러·설정 등은 왼쪽 패널 안에서 열린다
     · 자체 지도를 가진 화면(경로 지도·이례상황 지도·노선 지도·일정 지도·장소 선택, 라우트 meta.stage)은 패널을 접고 스테이지 위에 겹쳐 뜬다
     · /map 은 패널을 접고 지도만 (NFR-04, DESIGN.md §1)
     폰(가로 960px 미만, 안드로이드 앱 포함)은 docs/prototype.html 구조: 지도가 화면 전체, 홈(/)은 지도 + 검색바 + 정류장 시트,
     그 밖의 화면은 지도 위를 덮는 전체 화면. 레일 대신 햄버거 메뉴(SideDrawer) -->
<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useIsPhone } from '@/composables/useIsPhone'
import NavRail from '@/components/common/NavRail.vue'
import SideDrawer from '@/components/common/SideDrawer.vue'
import LogoutConfirm from '@/components/common/LogoutConfirm.vue'
import Toast from '@/components/common/Toast.vue'
import MapView from '@/views/MapView.vue'
import AssistantWindow from '@/components/assistant/AssistantWindow.vue'
import { useAlarmHotkey } from '@/composables/useAlarmHotkey'
import { useRoutineAlarmWatcher } from '@/composables/useRoutineAlarmWatcher'

const route = useRoute()
useAlarmHotkey() // 비상 알림 단축키: A·S·D 동시에 누르면 루틴 출발 알림이 지금 울림
useRoutineAlarmWatcher() // 앱이 열려 있는 동안: 서버가 출발 알림을 보내면 푸시와 별개로 화면에서 울림
/** 자체 지도 화면: 패널 대신 스테이지 전체에 */
const isStage = computed(() => !!route.meta.stage && route.path !== '/map')
/** 사용자가 패널 오른쪽 탭으로 접었는지 (네이버 지도의 "패널 접기") */
const collapsed = ref(false)
/** 폰의 홈(/)은 검색 패널이 아니라 지도 — 검색은 지도 위 검색바를 눌러 /search 로 들어간다 */
const phone = useIsPhone()
const phoneHome = computed(() => phone.value && route.path === '/')
/** 패널을 접는 경우: 지도만 보기(/map), 스테이지 화면, 폰의 홈, 또는 사용자가 접음(PC) */
const panelHidden = computed(() => route.path === '/map' || isStage.value || phoneHome.value || (collapsed.value && !phone.value))
/** 익명 메신저(/chat) 표시 — 폰에서 토스트를 입력창 위로 올리는 데 쓴다 (styles/desktop.css) */
const isChat = computed(() => route.path.startsWith('/chat'))
watch(isChat, (v) => document.body.classList.toggle('chat-route', v), { immediate: true })
</script>

<template>
  <div class="desk" :class="{ 'panel-hidden': panelHidden, 'is-stage': isStage }">
    <!-- 패널을 접어 둔 상태에서 레일의 기능을 누르면 패널을 다시 펼친다 -->
    <NavRail @click="collapsed = false" />
    <aside v-show="!panelHidden" class="panel">
      <router-view v-if="!isStage && route.path !== '/map' && !phoneHome" v-slot="{ Component }">
        <component :is="Component" />
      </router-view>
    </aside>
    <!-- 패널 접기/펼치기 탭 (스테이지 화면에서는 숨김) -->
    <button v-if="!isStage && route.path !== '/map'" type="button" class="fold" :class="{ closed: collapsed }" :aria-label="collapsed ? '패널 펼치기' : '패널 접기'" @click="collapsed = !collapsed">
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#5A6B86" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path :d="collapsed ? 'M9 6l6 6-6 6' : 'M15 6l-6 6 6 6'" /></svg>
    </button>
    <main class="stage">
      <!-- 항상 떠 있는 지도. 패널 화면들은 이 위에 정보를 겹쳐 보여 준다 -->
      <MapView class="stage-map" />
      <!-- 자체 지도를 가진 화면은 스테이지 전체를 덮는다 -->
      <div v-if="isStage" class="stage-view">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </div>
      <!-- 챗봇(TDY 교통 도우미): 우측 하단 아이콘 + 떠 있는 창. 자체 지도 화면 위에도 뜬다 -->
      <AssistantWindow />
    </main>
    <SideDrawer />
    <LogoutConfirm />
    <Toast />
  </div>
</template>

<style scoped>
.desk { position: relative; display: flex; width: 100%; height: 100vh; min-width: 760px; overflow: hidden; background: var(--surf2); color: var(--navy); }
.panel { position: relative; width: var(--panel-w); flex-shrink: 0; height: 100%; background: #fff; border-right: 1px solid var(--line2); box-shadow: 8px 0 30px rgba(16,41,78,.08); z-index: 10; overflow: hidden; }
.stage { position: relative; flex: 1; min-width: 0; height: 100%; }
.stage-view { position: absolute; inset: 0; z-index: 6; }
/* 네이버 지도식 패널 접기 탭: 패널 오른쪽 가장자리 가운데 */
.fold { position: absolute; top: 50%; left: calc(var(--rail-w) + var(--panel-w)); transform: translateY(-50%); z-index: 15; width: 22px; height: 52px; border-radius: 0 8px 8px 0; background: #fff; border: 1px solid var(--line2); border-left: 0; box-shadow: 4px 0 10px rgba(16,41,78,.08); display: flex; align-items: center; justify-content: center; }
.fold.closed { left: var(--rail-w); }
.fold:hover { background: var(--surf); }
/* 폰: 나란히 놓지 않고 겹친다 — 지도(스테이지)가 화면 전체, 패널 화면은 그 위를 전체로 덮는다. 100dvh = 키보드가 올라와도 입력창이 보이게 */
@media (max-width: 959px) {
  .desk { display: block; min-width: 0; height: 100dvh; }
  .panel { position: absolute; inset: 0; width: 100%; border-right: 0; box-shadow: none; }
  .stage { position: absolute; inset: 0; }
  /* 자체 지도 화면은 홈의 정류장 시트(z 8)·팝업(z 9)까지 덮는다 */
  .stage-view { z-index: 10; }
  .fold { display: none; }
}
</style>
