<!-- 챗봇(TDY 교통 도우미) — 지도 스테이지 우측 하단 아이콘 + 떠 있는 창 (화면 구성안 Main·Guide 보드)
     · 버튼형 대화: 대분류 → 소분류/기능 안내 → 화면 이동. 이전(마지막 턴 지우기)·처음으로
     · 입력창은 1단계에서 키워드 규칙(assistant/intent.js)으로 후보를 찾는다. 외부 API 호출 없음 (기능 안내만 /api/assistant/faq) -->
<script setup>
import { nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAssistantStore } from '@/stores/assistant'
import { CATEGORIES, CATEGORY_SCREENS, FEATURE_ACTIONS, EXAMPLES } from '@/assistant/flows'
import { matchIntent } from '@/assistant/intent'

const store = useAssistantStore()
const router = useRouter()
const text = ref('')
const body = ref(null)

/** 대분류 카드 아이콘 (화면 구성안 SVG 그대로) */
const CAT_ICONS = {
  route: '<circle cx="6" cy="18" r="2"/><circle cx="18" cy="6" r="2"/><path d="M8 18h6a3 3 0 0 0 0-6h-4a3 3 0 0 1 0-6h6"/>',
  bus: '<rect x="5" y="3" width="14" height="15" rx="3"/><path d="M5 11h14M8 21v-3M16 21v-3"/>',
  briefing: '<circle cx="12" cy="12" r="8"/><path d="M12 8v4l3 2"/>',
  guide: '<circle cx="12" cy="12" r="8"/><path d="M12 11v5M12 8h.01"/>',
}

const featureOf = (id) => store.features?.find((f) => f.id === id)

function pickCategory(c) {
  store.go(c.title, c.id === 'guide' ? 'guide' : 'category', { id: c.id })
}

/** 입력·예시 질문: 후보 0개 → 못 알아들음, 1개 → 바로 이동, 여러 개 → 버튼으로 고르게 */
function ask(q) {
  const s = q.trim()
  if (!s) return
  text.value = ''
  const found = matchIntent(s)
  if (found.length === 0) store.go(s, 'unknown')
  else if (found.length === 1) store.go(s, found[0].screen, { id: found[0].id })
  else store.go(s, 'candidates', { candidates: found })
}

// 새 턴이 생기면 맨 아래로
watch(() => store.log.length, async () => {
  await nextTick()
  if (body.value) body.value.scrollTop = body.value.scrollHeight
})
</script>

<template>
  <button type="button" class="as-fab" :aria-label="store.open ? '교통 도우미 닫기' : '교통 도우미 열기'" :aria-expanded="store.open" @click="store.toggle()">
    <svg v-if="store.open" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18" /></svg>
    <img v-else src="/brand/assistant-bell.png" alt="" width="32" height="32" />
  </button>

  <section v-if="store.open" class="as-win" aria-label="교통 도우미">
    <header class="as-head">
      <img src="/brand/assistant-bell.png" alt="" width="34" height="34" />
      <div class="as-title">
        <b>TDY 교통 도우미</b>
        <span>정류장 메신저와는 다른 안내 도우미예요</span>
      </div>
      <button type="button" class="as-homebtn" aria-label="처음으로" @click="store.home()">
        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M4 11l8-7 8 7v9h-5v-6h-6v6H4z" /></svg>
      </button>
    </header>

    <div ref="body" class="as-body">
      <template v-for="(t, i) in store.log" :key="i">
        <div v-if="t.user" class="bub-me">{{ t.user }}</div>

        <!-- 첫 화면 · 못 알아들었을 때: 대분류 카드 -->
        <template v-if="t.screen === 'home' || t.screen === 'unknown'">
          <div class="bub-bot">
            <template v-if="t.screen === 'home'">무엇을 도와드릴까요?<br />아래에서 고르거나 직접 물어보세요.</template>
            <template v-else>아직 이해하지 못했어요.<br />아래에서 골라 주세요.</template>
          </div>
          <div class="cats">
            <button v-for="c in CATEGORIES" :key="c.id" type="button" class="cat" @click="pickCategory(c)">
              <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true" v-html="CAT_ICONS[c.id]"></svg>
              <b>{{ c.title }}</b><span>{{ c.desc }}</span>
            </button>
          </div>
        </template>

        <!-- 대분류 (1단계: 기존 화면으로 연결) -->
        <template v-else-if="t.screen === 'category'">
          <div class="bub-bot">{{ CATEGORY_SCREENS[t.id].message }}</div>
          <div class="acts">
            <button v-for="a in CATEGORY_SCREENS[t.id].actions" :key="a.to" type="button" class="act" @click="router.push(a.to)">{{ a.label }}</button>
          </div>
        </template>

        <!-- 기능 목록 · 기능 상세 (문구는 서버 faq.json) -->
        <template v-else-if="t.screen === 'guide' || t.screen === 'feature'">
          <div v-if="store.faqLoading" class="bub-bot">불러오는 중…</div>
          <div v-else-if="store.faqError" class="bub-bot">
            기능 안내를 불러오지 못했어요.
            <button type="button" class="act ghost retry" @click="store.loadFaq()">다시 시도</button>
          </div>
          <template v-else-if="store.features && t.screen === 'guide'">
            <div class="bub-bot">어떤 기능이 궁금하세요?</div>
            <div class="list">
              <button v-for="f in store.features" :key="f.id" type="button" class="item" @click="store.go(f.title, 'feature', { id: f.id })">{{ f.title }}</button>
            </div>
          </template>
          <article v-else-if="featureOf(t.id)" class="card">
            <b>{{ featureOf(t.id).title }}</b>
            <p>{{ featureOf(t.id).description }}</p>
            <div v-if="featureOf(t.id).howTo" class="howto">
              <b>이용 방법</b>
              <ol><li v-for="h in featureOf(t.id).howTo" :key="h">{{ h }}</li></ol>
            </div>
            <div v-if="featureOf(t.id).status" class="status"><b>현재 상태</b><span>{{ featureOf(t.id).status }}</span></div>
            <div v-if="FEATURE_ACTIONS[t.id]?.length" class="acts">
              <button v-for="(a, k) in FEATURE_ACTIONS[t.id]" :key="a.to" type="button" class="act" :class="{ ghost: k > 0 }" @click="router.push(a.to)">{{ a.label }}</button>
            </div>
          </article>
        </template>

        <!-- 입력이 여러 후보에 걸림: 사용자가 고른다 -->
        <template v-else-if="t.screen === 'candidates'">
          <div class="bub-bot">어떤 걸 찾으세요?</div>
          <div class="list">
            <button v-for="c in t.candidates" :key="c.label" type="button" class="item" @click="store.go(c.label, c.screen, { id: c.id })">{{ c.label }}</button>
          </div>
        </template>
      </template>
    </div>

    <footer class="as-foot">
      <template v-if="store.log.length === 1">
        <span class="hint">이렇게 물어볼 수도 있어요</span>
        <div class="chips">
          <button v-for="q in EXAMPLES" :key="q" type="button" class="chip" @click="ask(q)">{{ q }}</button>
        </div>
      </template>
      <div v-else class="chips">
        <button type="button" class="chip" @click="store.back()">← 이전</button>
        <button type="button" class="chip" @click="store.home()">처음으로</button>
      </div>
      <form class="as-input" @submit.prevent="ask(text)">
        <input v-model="text" type="text" placeholder="궁금한 정보를 입력하세요." aria-label="궁금한 정보 입력" />
        <button type="submit" class="send" aria-label="보내기">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M4 12l16-8-6 16-2.5-5.5z" /></svg>
        </button>
      </form>
    </footer>
  </section>
</template>

<style scoped>
/* 아이콘: 지도 버튼 열(right 16px, 48px)과 가운데를 맞춘 56px. 창: 버튼 열 왼쪽 */
.as-fab { position: absolute; right: 12px; bottom: 24px; z-index: 7; width: 56px; height: 56px; border: 0; border-radius: 18px; background: #fff; color: var(--navy); display: flex; align-items: center; justify-content: center; box-shadow: var(--shadow-float); }
.as-fab:hover { background: var(--surf); }
.as-win { position: absolute; right: 80px; bottom: 24px; z-index: 7; width: 380px; height: 600px; max-height: calc(100% - 48px); border-radius: 20px; background: #fff; box-shadow: 0 10px 30px rgba(16,41,78,.22), 0 0 0 1px rgba(16,41,78,.08); display: flex; flex-direction: column; overflow: hidden; color: var(--navy); }
.as-head { display: flex; align-items: center; gap: 10px; padding: 14px 12px 12px 16px; border-bottom: 1px solid var(--line2); }
.as-head img { flex-shrink: 0; }
.as-title { flex: 1; display: flex; flex-direction: column; line-height: 1.25; }
.as-title b { font-size: 15px; }
.as-title span { font-size: 11px; color: var(--sub); }
.as-homebtn { width: 36px; height: 36px; border: 0; border-radius: 10px; background: var(--surf); color: var(--navy); display: flex; align-items: center; justify-content: center; }
.as-body { flex: 1; overflow: auto; padding: 16px; background: var(--surf); display: flex; flex-direction: column; gap: 10px; }
.bub-bot { align-self: flex-start; max-width: 85%; padding: 10px 12px; border-radius: 4px 14px 14px 14px; background: #fff; box-shadow: var(--shadow-card); font-size: 14px; line-height: 1.5; color: var(--body); }
.bub-me { align-self: flex-end; max-width: 85%; padding: 8px 12px; border-radius: 14px 4px 14px 14px; background: var(--primary); color: #fff; font-size: 13px; font-weight: 500; }
.cats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.cat { text-align: left; border: 1px solid var(--line2); border-radius: 14px; background: #fff; padding: 12px; display: flex; flex-direction: column; gap: 6px; color: var(--navy); }
.cat svg { color: var(--primary); }
.cat b { font-size: 14px; }
.cat span { font-size: 12px; color: var(--sub); }
.list { display: flex; flex-direction: column; gap: 6px; }
.item { text-align: left; border: 1px solid var(--line2); border-radius: 12px; background: #fff; padding: 10px 12px; font-size: 14px; font-weight: 500; color: var(--navy); }
.cat:hover, .item:hover { border-color: var(--primary); }
.card { align-self: stretch; padding: 14px; border-radius: 4px 14px 14px 14px; background: #fff; box-shadow: var(--shadow-card); display: flex; flex-direction: column; gap: 10px; }
.card > b { font-size: 15px; }
.card p { margin: 0; font-size: 14px; line-height: 1.55; color: var(--body); }
.howto { display: flex; flex-direction: column; gap: 4px; font-size: 13px; color: var(--body); }
.howto ol { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 4px; line-height: 1.5; }
.status { display: flex; gap: 8px; align-items: flex-start; padding: 8px 10px; border-radius: 10px; background: var(--accent-soft); font-size: 12px; line-height: 1.45; color: var(--navy); }
.status b { flex-shrink: 0; }
.acts { display: flex; flex-wrap: wrap; gap: 6px; }
.act { border: 1px solid var(--primary); border-radius: 10px; background: var(--primary); color: #fff; padding: 7px 11px; font-size: 13px; font-weight: 700; }
.act.ghost { background: #fff; color: var(--primary); }
.retry { margin-top: 8px; display: block; }
.as-foot { padding: 10px 12px 12px; border-top: 1px solid var(--line2); display: flex; flex-direction: column; gap: 8px; }
.hint { font-size: 11px; color: var(--sub); }
.chips { display: flex; flex-wrap: wrap; gap: 6px; }
.chip { border: 1px solid var(--line); border-radius: 999px; background: #fff; padding: 6px 10px; font-size: 12px; color: var(--body); }
.as-input { display: flex; align-items: center; gap: 8px; height: 44px; padding: 0 6px 0 12px; border: 1px solid var(--line); border-radius: 12px; }
.as-input input { flex: 1; min-width: 0; border: 0; outline: none; font-size: 14px; background: transparent; }
.send { width: 34px; height: 34px; border: 0; border-radius: 10px; background: var(--primary); color: #fff; display: flex; align-items: center; justify-content: center; }
</style>
