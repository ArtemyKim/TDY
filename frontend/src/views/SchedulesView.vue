<!-- 스케줄러 — 프로토타입(TDY 프로토타입 · 일정 스케줄러) 화면 구성을 따른다.
     월간 달력(일정은 색 라벨로) → 날짜를 고르면 아래에 그날 일정 목록 → 오른쪽 아래 + 로 추가.
     일정 행/달력 칸을 우클릭(또는 꾹 누르기)하면 수정·삭제 메뉴, 삭제는 확인 시트 + 되돌리기 토스트.
     그날 이례상황(/incidents?date=)이 일정 경로의 버스 노선에 걸리면 행에 칩을 단다. 저장: 계정별 서버(stores/schedule.js → api/schedule.js, API.md §11-1) -->
<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import { useScheduleStore } from '@/stores/schedule'
import { useAuthStore } from '@/stores/auth'
import { useToast } from '@/composables/useToast'
import { listIncidents } from '@/api/incident'
import { legColor } from '@/composables/useItineraryDraw'
import { todayISO } from '@/utils/time'

const router = useRouter()
const route = useRoute()
const schedules = useScheduleStore()
const auth = useAuthStore()
const { toast } = useToast()

/* ---------- 달력 ---------- */
const DOW = ['일', '월', '화', '수', '목', '금', '토']
const today = todayISO()
const nowHHMM = () => { const d = new Date(); return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}` }
const parseISO = (iso) => new Date(iso + 'T00:00:00')
// 처음 열 때 ?date= 가 있으면 그 날짜(일정 저장 뒤 돌아올 때), 없으면 오늘
const initial = typeof route.query.date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(route.query.date) ? route.query.date : today
const selected = ref(initial)
const view = ref({ y: parseISO(initial).getFullYear(), m: parseISO(initial).getMonth() }) // 보고 있는 달

/** 달력 칸 42개(6주) — 앞뒤 달 날짜 포함, 일요일 시작 */
const cells = computed(() => {
  const first = new Date(view.value.y, view.value.m, 1)
  const start = new Date(first)
  start.setDate(1 - first.getDay())
  return Array.from({ length: 42 }, (_, i) => {
    const d = new Date(start)
    d.setDate(start.getDate() + i)
    const iso = todayISO(d)
    return { iso, day: d.getDate(), dow: d.getDay(), other: d.getMonth() !== view.value.m, past: iso < today, items: schedules.byDate(iso) }
  })
})
function moveMonth(n) {
  const d = new Date(view.value.y, view.value.m + n, 1)
  view.value = { y: d.getFullYear(), m: d.getMonth() }
}
function goToday() {
  selected.value = today
  view.value = { y: parseISO(today).getFullYear(), m: parseISO(today).getMonth() }
}
function pickDay(c) {
  selected.value = c.iso
  if (c.other) view.value = { y: parseISO(c.iso).getFullYear(), m: parseISO(c.iso).getMonth() }
}
const selDate = computed(() => parseISO(selected.value))
const headLabel = computed(() => `${selDate.value.getMonth() + 1}월 ${selDate.value.getDate()}일 ${DOW[selDate.value.getDay()]}요일`)
const list = computed(() => schedules.byDate(selected.value))
/** 고른 날에 일정이 없을 때 보여줄 "다음 일정" 하나 */
const nextOne = computed(() => (list.value.length ? null : schedules.upcoming(today, nowHHMM())[0] || null))
const dayLabel = (iso) => {
  if (iso === today) return '오늘'
  const d = parseISO(iso)
  const diff = Math.round((d - parseISO(today)) / 86400000)
  return diff === 1 ? '내일' : `${d.getMonth() + 1}월 ${d.getDate()}일 (${DOW[d.getDay()]})`
}
/** 색을 연하게 (라벨 배경) — #RRGGBB 뒤에 투명도 */
const tint = (c) => (c || '#4472B8') + '22'

/* ---------- 그날 이례상황 → 일정 경로의 버스 노선과 대조 ---------- */
const incidents = ref([]) // Incident[] (affectedRouteIds 포함)
async function loadIncidents() {
  try {
    const res = await listIncidents({ date: selected.value })
    incidents.value = Array.isArray(res) ? res : []
  } catch (e) {
    incidents.value = []
  }
}
function routeIdsOf(it) {
  const ids = new Set()
  for (const l of it?.legs || []) for (const r of l.routes || []) if (r.routeId != null) ids.add(String(r.routeId))
  return ids
}
/** 일정 경로의 버스 노선이 영향 노선에 들어 있는 이례상황 (노선 단위) */
function incidentsOf(s) {
  const ids = routeIdsOf(s.itinerary)
  if (!ids.size) return []
  return incidents.value.filter((i) => (i.affectedRouteIds || []).some((r) => ids.has(String(r))))
}
watch(selected, loadIncidents)
onMounted(loadIncidents)
// 일정은 계정별 서버 저장 (API.md §11-1)
onMounted(() => schedules.ensureLoaded())

/* ---------- 표시 ---------- */
function segs(it) {
  return (it?.legs || []).map((l) => ({ grow: Math.max(1, (l.min || 1) / 4), color: legColor(l) }))
}
function summary(it) {
  if (!it) return '경로 없음 · 수정에서 경로 찾기'
  const t = it.totalMin >= 60 ? `${Math.floor(it.totalMin / 60)}시간${it.totalMin % 60 ? ' ' + (it.totalMin % 60) + '분' : ''}` : `${it.totalMin}분`
  return `${t} · 환승 ${it.transfers ?? 0}회`
}
const isPast = (s) => s.date < today || (s.date === today && (s.time || '') <= nowHHMM())
/** 행 클릭: 경로가 있으면 지도, 없으면 수정 화면 */
function openSchedule(s) {
  router.push(s.itinerary ? `/schedules/${s.id}/map` : `/schedules/${s.id}`)
}

/* ---------- 우클릭·꾹 누르기 메뉴 (수정 / 삭제) ---------- */
const scrEl = ref(null)
const menu = ref(null) // { ids:[], top, left, title }
const delTarget = ref(null) // 삭제 확인 시트에 올라간 일정
let pressTimer = null
function openMenu(e, items, title) {
  if (!items.length || !scrEl.value) return
  const box = scrEl.value.getBoundingClientRect()
  const H = 48 + items.length * 100 // 메뉴 대략 높이 (제목 + 항목당 수정·삭제 2줄)
  let top = e.clientY - box.top + 6
  if (top + H > box.height - 12) top = Math.max(12, e.clientY - box.top - H - 6)
  const left = Math.max(12, Math.min(box.width - 250 - 12, e.clientX - box.left - 40))
  menu.value = { ids: items.map((s) => s.id), top, left, title }
  try { navigator.vibrate?.(10) } catch (err) { /* ignore */ }
}
function onContext(e, items, title) {
  e.preventDefault()
  if (delTarget.value) return
  openMenu(e, items, title)
}
// 터치·마우스 꾹 누르기(500ms) — 움직이면 취소
function pressStart(e, items, title) {
  if (e.button !== undefined && e.button !== 0) return
  clearTimeout(pressTimer)
  const x = e.clientX, y = e.clientY
  pressTimer = setTimeout(() => { suppressNext = true; openMenu({ clientX: x, clientY: y }, items, title) }, 500)
}
function pressEnd() { clearTimeout(pressTimer) }
// 꾹 누르기로 메뉴를 연 직후 손을 떼면 click 이 한 번 따라온다 — 그 클릭은 삼킨다 (안 그러면 날짜가 바뀌고 메뉴가 바로 닫힘)
let suppressNext = false
function onClickCapture(e) {
  if (!suppressNext) return
  suppressNext = false
  e.stopPropagation()
  e.preventDefault()
}
const menuItems = computed(() => (menu.value ? menu.value.ids.map((id) => schedules.get(id)).filter(Boolean) : []))
function closeOverlays() { menu.value = null; delTarget.value = null }
function editFromMenu(s) { closeOverlays(); router.push(`/schedules/${s.id}`) }
function askDelete(s) { menu.value = null; delTarget.value = s }
async function confirmDelete() {
  const s = delTarget.value
  if (!s) return
  closeOverlays()
  try {
    await schedules.remove(s.id)
  } catch (e) {
    return toast('일정을 삭제하지 못했어요')
  }
  toast(`"${s.title || s.to?.name}" 일정을 삭제했어요`, {
    actionLabel: '되돌리기',
    onAction: () => schedules.restore(s).catch(() => toast('되돌리지 못했어요')),
  })
}
function onKey(e) { if (e.key === 'Escape') closeOverlays() }
onMounted(() => document.addEventListener('keydown', onKey))
onBeforeUnmount(() => { document.removeEventListener('keydown', onKey); clearTimeout(pressTimer) })

/* 구글 캘린더 연결 여부 표시 (연동 화면에서 저장) */
const gcalConnected = computed(() => { try { return localStorage.getItem('tdy.gcal.connected') === '1' } catch (e) { return false } })
</script>

<template>
  <div ref="scrEl" class="scr gray" @click.capture="onClickCapture" @click="menu && closeOverlays()">
    <!-- 머리: 뒤로 · 월/연도 · 이전/다음 · 오늘 · 캘린더 연동 -->
    <div class="row top">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/')"><Icon name="back" /></button>
      <span class="month"><b>{{ view.m + 1 }}월</b><span class="num year">{{ view.y }}</span></span>
      <span class="row" style="gap:2px;margin-left:4px">
        <button type="button" class="nav" aria-label="이전 달" style="transform:scaleX(-1)" @click="moveMonth(-1)"><Icon name="chev" color="#66769A" :size="18" /></button>
        <button type="button" class="nav" aria-label="다음 달" @click="moveMonth(1)"><Icon name="chev" color="#66769A" :size="18" /></button>
      </span>
      <div class="row" style="margin-left:auto;gap:6px">
        <button type="button" class="todaybtn" @click="goToday">오늘</button>
        <button type="button" class="iconbtn calbtn" aria-label="캘린더 연동" title="Google 캘린더에서 가져오기" @click="router.push('/schedules/sync')">
          <Icon name="cal" :size="20" /><span v-if="gcalConnected" class="dot-on"></span>
        </button>
      </div>
    </div>
    <button v-if="auth.isLoggedIn && !auth.settings.push" type="button" class="row warnbar" @click="router.push('/settings')">
      <Icon name="warn" /><span style="flex:1">푸시 알림이 꺼져 있어 출발 알림이 오지 않아요</span>
    </button>

    <div class="scroll col" style="padding-bottom:96px">
      <!-- 월간 달력 -->
      <div class="cal">
        <div class="grid dows">
          <span v-for="(d, i) in DOW" :key="d" :class="{ sun: i === 0, sat: i === 6 }">{{ d }}</span>
        </div>
        <div class="grid">
          <button
            v-for="c in cells"
            :key="c.iso"
            type="button"
            class="cell"
            :class="{ other: c.other }"
            :aria-pressed="c.iso === selected"
            :aria-label="`${c.iso.slice(5).replace('-', '월 ')}일 일정 ${c.items.length}개`"
            @click="pickDay(c)"
            @contextmenu="onContext($event, c.items, dayLabel(c.iso))"
            @pointerdown="pressStart($event, c.items, dayLabel(c.iso))"
            @pointerup="pressEnd"
            @pointercancel="pressEnd"
            @pointerleave="pressEnd"
          >
            <span class="num dnum" :class="{ today: c.iso === today, sel: c.iso === selected && c.iso !== today, sun: c.dow === 0, sat: c.dow === 6 }">{{ c.day }}</span>
            <span v-for="s in c.items.slice(0, 2)" :key="s.id" class="ev" :class="{ past: c.past, off: !s.on }" :style="`background:${tint(s.color)};color:${s.color}`">{{ s.title || s.to?.name }}</span>
            <span v-if="c.items.length > 2" class="more">+{{ c.items.length - 2 }}</span>
          </button>
        </div>
      </div>

      <!-- 고른 날 일정 -->
      <div class="row" style="padding:14px 16px 8px;gap:8px">
        <span style="font-size:15px;font-weight:800">{{ headLabel }}</span>
        <span v-if="selected === today" class="pill" style="background:var(--navy);color:#fff;padding:2px 8px">오늘</span>
        <span style="margin-left:auto;font-size:12px;color:var(--cap)">{{ list.length ? list.length + '개' : '' }}</span>
      </div>
      <div class="daylist">
        <template v-if="list.length">
          <div
            v-for="s in list"
            :key="s.id"
            class="row srow"
            :class="{ dim: isPast(s) || !s.on }"
            @contextmenu="onContext($event, [s], dayLabel(s.date))"
          >
            <button type="button" class="row srow-main" @click="openSchedule(s)">
            <span class="bar" :style="`background:${s.color}`"></span>
            <span class="col when"><b class="num">{{ s.time }}</b><span>출발</span></span>
            <span class="col" style="flex:1;min-width:0;gap:3px">
              <span class="ellipsis" style="font-size:15px;font-weight:700">{{ s.title || s.to?.name }}</span>
              <span class="row ellipsis" style="gap:5px;font-size:12px;color:var(--sub)">
                <span class="ellipsis" style="max-width:45%">{{ s.from?.name || '출발지 없음' }}</span><span style="color:var(--chk-border)">→</span><span class="ellipsis" style="max-width:45%">{{ s.to?.name }}</span>
              </span>
              <span v-if="s.itinerary" class="row" style="gap:3px;height:6px;width:100%"><span v-for="(g, i) in segs(s.itinerary)" :key="i" :style="`flex-grow:${g.grow};height:100%;border-radius:3px;background:${g.color}`"></span></span>
              <span style="font-size:11px;color:var(--cap)">{{ summary(s.itinerary) }}{{ s.src === 'google' ? ' · Google 캘린더' : '' }}</span>
              <IncidentChip v-if="incidentsOf(s).length" :incident="incidentsOf(s)[0]" prefix="이 일정 경로에 이례상황 있음" :count="incidentsOf(s).length" @click.stop="router.push(`/transit/incident/${incidentsOf(s)[0].id}`)" />
            </span>
            <Icon name="chev" />
            </button>
            <!-- 수정·삭제는 눈에 보이는 버튼으로 (우클릭·꾹 누르기 메뉴도 그대로 둔다) -->
            <span class="rowacts">
              <button type="button" class="rowbtn" aria-label="일정 수정" title="수정" @click="router.push(`/schedules/${s.id}`)"><Icon name="pencil" /></button>
              <button type="button" class="rowbtn del" aria-label="일정 삭제" title="삭제" @click="askDelete(s)"><Icon name="trash" /></button>
            </span>
          </div>
        </template>
        <div v-else class="emptyrow">일정이 없어요 · 오른쪽 아래 + 로 추가해 보세요</div>
      </div>
      <template v-if="nextOne">
        <span style="padding:16px 16px 6px;font-size:12px;font-weight:700;color:var(--cap)">다음 일정 · {{ dayLabel(nextOne.date) }}</span>
        <div class="daylist">
          <button type="button" class="row srow" @click="openSchedule(nextOne)" @contextmenu="onContext($event, [nextOne], dayLabel(nextOne.date))">
            <span class="bar" :style="`background:${nextOne.color}`"></span>
            <span class="col when"><b class="num">{{ nextOne.time }}</b><span>출발</span></span>
            <span class="col" style="flex:1;min-width:0;gap:3px">
              <span class="ellipsis" style="font-size:15px;font-weight:700">{{ nextOne.title || nextOne.to?.name }}</span>
              <span style="font-size:12px;color:var(--sub)" class="ellipsis">{{ nextOne.from?.name || '출발지 없음' }} → {{ nextOne.to?.name }}</span>
            </span>
            <Icon name="chev" />
          </button>
        </div>
      </template>
      <div style="margin:18px 16px 0;font-size:12px;color:var(--cap);text-align:center;line-height:1.5">일정은 내 계정에 저장돼요</div>
    </div>

    <!-- 추가 -->
    <button type="button" class="fab" aria-label="일정 추가" @click="router.push(`/schedules/new?date=${selected}`)"><Icon name="plus" /></button>

    <!-- 우클릭 메뉴 -->
    <template v-if="menu && menuItems.length">
      <button type="button" class="scrim" aria-label="메뉴 닫기" @click.stop="closeOverlays"></button>
      <div class="cm" role="menu" :style="`top:${menu.top}px;left:${menu.left}px`" @click.stop>
        <div v-if="menuItems.length > 1" class="cm-title" style="font-weight:700;color:var(--navy)">{{ menu.title }} · 일정 {{ menuItems.length }}개</div>
        <template v-for="s in menuItems" :key="s.id">
          <div class="cm-title"><span class="cdot" :style="`background:${s.color}`"></span>{{ s.title || s.to?.name }} · {{ menuItems.length > 1 ? s.time : menu.title + ' ' + s.time }}</div>
          <button type="button" class="cm-it" role="menuitem" @click="editFromMenu(s)"><span>수정</span><Icon name="gear" :size="18" /></button>
          <button type="button" class="cm-it red" role="menuitem" @click="askDelete(s)"><span>삭제</span><Icon name="x" color="#E8352B" :size="18" /></button>
        </template>
      </div>
    </template>

    <!-- 삭제 확인 시트 -->
    <template v-if="delTarget">
      <button type="button" class="scrim" aria-label="닫기" @click.stop="closeOverlays"></button>
      <div class="as" role="alertdialog" aria-label="일정 삭제" @click.stop>
        <div class="as-grp">
          <div class="as-title">"{{ delTarget.title || delTarget.to?.name }}" 일정을 삭제할까요?<br />삭제 뒤 5초 안에 되돌릴 수 있어요.</div>
          <button type="button" class="as-it red" @click="confirmDelete">일정 삭제</button>
        </div>
        <div class="as-grp"><button type="button" class="as-it bold" @click="closeOverlays">취소</button></div>
      </div>
    </template>
  </div>
</template>

<style scoped>
/* 스크롤 영역의 자식은 줄어들지 않게 — 안 그러면 달력·일정 행이 눌려 위아래 글자가 겹친다 */
.scroll > * { flex-shrink: 0; }
.top { gap: 2px; padding: 0 10px 6px 4px; background: #fff; }
.month { display: flex; align-items: baseline; gap: 6px; }
.month b { font-size: 24px; font-weight: 800; letter-spacing: -.5px; }
.month .year { font-size: 14px; color: var(--cap); }
.nav { width: 28px; height: 28px; border-radius: 8px; display: flex; align-items: center; justify-content: center; }
.nav:hover, .todaybtn:hover { background: var(--surf); }
.todaybtn { height: 30px; padding: 0 10px; border-radius: 8px; border: 1px solid var(--line2); font-size: 12px; font-weight: 700; color: var(--body); }
.calbtn { width: 38px; height: 38px; position: relative; }
.dot-on { position: absolute; right: 7px; top: 7px; width: 7px; height: 7px; border-radius: 50%; background: #3CA370; border: 1.5px solid #fff; }
.warnbar { gap: 8px; padding: 8px 16px; background: var(--warn-soft); font-size: 12px; text-align: left; flex-shrink: 0; width: 100%; }

/* 달력 */
.cal { background: #fff; padding: 0 4px 4px; }
.grid { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); }
.dows { padding: 2px 0 4px; }
.dows span { text-align: center; font-size: 11px; font-weight: 500; color: var(--cap); }
.dows .sun { color: #D9534F; }
.dows .sat { color: var(--primary); }
.cell { flex-shrink: 0; display: flex; flex-direction: column; align-items: stretch; gap: 2px; height: 66px; padding: 3px 1px 2px; border-top: 1px solid #EEF1F6; min-width: 0; overflow: hidden; text-align: left; user-select: none; -webkit-user-select: none; }
.cell:hover { background: #FAFBFD; }
.cell.other { opacity: .45; }
.dnum { align-self: center; width: 22px; height: 22px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 500; color: var(--navy); flex-shrink: 0; }
.dnum.sun { color: #D9534F; }
.dnum.sat { color: var(--primary); }
.dnum.sel { background: var(--surf2); font-weight: 700; }
.dnum.today { background: var(--navy); color: #fff; font-weight: 700; }
.ev { display: block; height: 14px; line-height: 14px; padding: 0 3px; border-radius: 3px; font-size: 10px; font-weight: 500; letter-spacing: -.2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.ev.past { opacity: .45; }
.ev.off { opacity: .45; text-decoration: line-through; }
.more { font-size: 10px; color: var(--cap); padding-left: 3px; line-height: 11px; }

/* 그날 일정 목록 */
.daylist { background: #fff; display: flex; flex-direction: column; }
.srow { flex-shrink: 0; height: auto; gap: 12px; min-height: 60px; padding: 10px 16px; border-top: 1px solid #F1F3F7; text-align: left; width: 100%; user-select: none; -webkit-user-select: none; }
/* 행 본문(누르면 일정 열기) + 오른쪽 수정·삭제 버튼 */
.srow-main { flex: 1; min-width: 0; gap: 12px; text-align: left; }
.rowacts { display: flex; align-items: center; gap: 4px; flex-shrink: 0; }
.rowbtn { width: 34px; height: 34px; border-radius: 10px; display: flex; align-items: center; justify-content: center; background: var(--surf); }
.rowbtn:hover { background: var(--surf2); }
.rowbtn.del:hover { background: var(--warn-soft); }
.srow:first-child { border-top: 0; }
.srow:hover { background: #FAFBFD; }
.srow.dim { opacity: .55; }
.bar { width: 4px; align-self: stretch; border-radius: 2px; flex-shrink: 0; }
.when { width: 44px; flex-shrink: 0; gap: 1px; }
.when b { font-size: 15px; font-weight: 700; }
.when span { font-size: 10px; color: var(--cap); }
.emptyrow { padding: 18px 16px; font-size: 13px; color: var(--cap); line-height: 1.5; }

.fab { position: absolute; right: 20px; bottom: 30px; width: 56px; height: 56px; border-radius: 50%; background: var(--primary); display: flex; align-items: center; justify-content: center; box-shadow: 0 8px 20px rgba(68,114,184,.4); z-index: 5; }

/* 우클릭 메뉴 · 삭제 시트 (프로토타입 .cm / .as) */
.scrim { position: absolute; inset: 0; z-index: 30; background: rgba(16,41,78,.28); backdrop-filter: blur(2px); border: 0; padding: 0; }
.cm { position: absolute; width: 250px; max-height: 70%; overflow-y: auto; z-index: 32; background: rgba(255,255,255,.98); border-radius: 13px; box-shadow: 0 10px 40px rgba(16,41,78,.3); animation: pop .16s ease-out; }
@keyframes pop { from { transform: scale(.9); opacity: 0 } to { transform: none; opacity: 1 } }
.cm-title { padding: 9px 16px; font-size: 12px; color: var(--sub); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.cm-title + .cm-title { border-top: 1px solid #E5E8EE; padding-top: 10px; }
.cdot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 6px; }
.cm-it { display: flex; align-items: center; justify-content: space-between; height: 44px; padding: 0 16px; font-size: 15px; color: var(--navy); width: 100%; text-align: left; border-top: 1px solid #E5E8EE; }
.cm-it:hover { background: #F1F3F7; }
.cm-it.red { color: #E8352B; }
.as { position: absolute; left: 8px; right: 8px; bottom: 12px; z-index: 32; display: flex; flex-direction: column; gap: 8px; animation: up .2s ease-out; }
@keyframes up { from { transform: translateY(30px); opacity: .6 } to { transform: none; opacity: 1 } }
.as-grp { background: rgba(255,255,255,.98); border-radius: 14px; overflow: hidden; display: flex; flex-direction: column; }
.as-title { padding: 12px 16px; font-size: 13px; color: var(--sub); text-align: center; line-height: 1.5; }
.as-it { height: 54px; font-size: 17px; color: #2F6FE0; text-align: center; width: 100%; border-top: 1px solid #E5E8EE; }
.as-it.red { color: #E8352B; }
.as-it.bold { font-weight: 700; border-top: 0; }
.as-it:hover { background: #F1F3F7; }
@media (prefers-reduced-motion: reduce) { .cm, .as { animation: none } }
</style>
