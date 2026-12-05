<script setup lang="ts">
import { inject, nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue'
import { suspendedWorkspaceKey } from '../lib/workspaces.ts'
defineProps({ title: String, busy: Boolean, drawer: Boolean })
const emit = defineEmits(['close'])
const dialog = ref<HTMLDialogElement | null>(null)
const titleId = useId()
const workspaceSuspended = inject(suspendedWorkspaceKey)
let previous: HTMLElement | null = null
/** 在首尾循环Tab焦点；原生模态仍负责背景不可交互和Escape事件。 */
function containTab(event: KeyboardEvent) {
  if (event.key !== 'Tab' || !dialog.value) return
  const controls = [
    ...dialog.value.querySelectorAll<HTMLElement>('button, input, select, textarea, a[href], [tabindex]'),
  ].filter(
    (element) =>
      element.tabIndex >= 0 && !element.matches(':disabled') && element.getClientRects().length,
  )
  const first = controls[0]
  const last = controls.at(-1)
  if (!first) {
    event.preventDefault()
    dialog.value.focus()
  } else if (event.shiftKey && document.activeElement === first) {
    event.preventDefault()
    last?.focus()
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault()
    first.focus()
  }
}
function show() {
  if (dialog.value && !dialog.value.open && !workspaceSuspended?.value) dialog.value.showModal()
}
onMounted(() => {
  previous = document.activeElement instanceof HTMLElement ? document.activeElement : null
  show()
})
/** 暂停时释放浏览器的模态焦点限制；权限恢复后打开原表单。 */
if (workspaceSuspended) watch(workspaceSuspended, (suspended) => {
  if (suspended) dialog.value?.close()
  else nextTick(show)
}, { flush: 'sync' })
onUnmounted(() => {
  dialog.value?.close()
  previous?.focus()
})
</script>
<template>
  <dialog
    ref="dialog"
    class="management-dialog"
    :class="{ drawer }"
    :aria-labelledby="titleId"
    tabindex="-1"
    @keydown="containTab"
    @cancel.prevent="!busy && emit('close')"
  >
    <header class="dialog-heading">
      <h2 :id="titleId">{{ title }}</h2>
      <button aria-label="关闭" :disabled="busy" class="text-button" @click="emit('close')">
        ×
      </button>
    </header>
    <div class="modal-body"><slot /></div>
  </dialog>
</template>
<style scoped>
.management-dialog.drawer {
  position: fixed;
  inset: 0 0 0 auto;
  margin: 0;
  width: min(760px, 100vw);
  max-width: 100vw;
  height: 100dvh;
  max-height: 100dvh;
  border-radius: 0;
  padding: 0;
  overflow: hidden;
}
.drawer .dialog-heading {
  margin: 0;
  padding: 22px 24px;
}
.drawer .dialog-heading h2,
.drawer .dialog-heading button {
  margin-bottom: 0;
}
.drawer .modal-body {
  max-height: calc(100dvh - 86px);
  overflow-y: auto;
  padding: 24px;
}
</style>
