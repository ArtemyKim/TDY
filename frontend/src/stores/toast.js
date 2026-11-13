// 토스트 스토어 — 하단 네이비 알약 메시지 1.8초, 되돌리기 같은 액션 버튼 지원 (프로토타입 toast()) (NFR-04)
import { defineStore } from 'pinia'

let timer = null

export const useToastStore = defineStore('toast', {
  state: () => ({
    text: '',
    on: false,
    actionLabel: '', // 예: '되돌리기'
    onAction: null, // 액션 버튼 콜백
  }),
  actions: {
    /**
     * @param {string} text 메시지
     * @param {{ ms?:number, actionLabel?:string, onAction?:Function }} opts
     */
    show(text, opts = {}) {
      this.text = text
      this.actionLabel = opts.actionLabel || ''
      this.onAction = opts.onAction || null
      this.on = true
      clearTimeout(timer)
      timer = setTimeout(() => this.hide(), opts.ms || (opts.actionLabel ? 4000 : 1800))
    },
    hide() {
      this.on = false
      this.onAction = null
      this.actionLabel = ''
    },
    runAction() {
      const fn = this.onAction
      this.hide()
      if (fn) fn()
    },
  },
})
