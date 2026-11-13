// 토스트 컴포저블 — 프로토타입 toast(text) 와 같은 호출감으로 스토어를 감싼다 (NFR-04)
import { useToastStore } from '@/stores/toast'

export function useToast() {
  const store = useToastStore()
  /** toast('문구') 또는 toast('문구', { actionLabel:'되돌리기', onAction }) */
  const toast = (text, opts) => store.show(text, opts)
  return { toast, hide: () => store.hide() }
}
