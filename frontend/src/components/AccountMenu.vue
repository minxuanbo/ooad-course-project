<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { session } from '../api.ts'
import AppIcon from './AppIcon.vue'
import ChangePasswordDialog from './ChangePasswordDialog.vue'

defineEmits(['logout'])
const menu = ref<HTMLElement | null>(null)
const trigger = ref<HTMLButtonElement | null>(null)
const first = ref<HTMLButtonElement | null>(null)
const expanded = ref(false)
const editing = ref(false)
const route = useRoute()
const user = computed(() => session.me?.user)
const initials = computed(() => Array.from(user.value?.name || user.value?.username || '').slice(-2).join(''))

/** 点击外部或 Tab 离开时收起，不抢走目标控件的焦点。 */
function closeOutside(event: Event) {
  if (!menu.value?.contains(event.target as Node)) expanded.value = false
}
function dismiss() {
  expanded.value = false
  trigger.value?.focus()
}
function openPassword() {
  dismiss()
  editing.value = true
}
onMounted(() => {
  document.addEventListener('pointerdown', closeOutside)
  document.addEventListener('focusin', closeOutside)
})
onUnmounted(() => {
  document.removeEventListener('pointerdown', closeOutside)
  document.removeEventListener('focusin', closeOutside)
})
watch(() => route.fullPath, () => {
  expanded.value = false
  editing.value = false
})
</script>

<template>
  <div v-if="user" ref="menu" class="account" @keydown.esc.prevent="dismiss">
    <button
      ref="trigger"
      class="account-trigger"
      type="button"
      :aria-label="'账号菜单，' + user.name + '，' + user.username"
      :aria-expanded="expanded"
      aria-controls="account-actions"
      @click="expanded = !expanded"
      @keydown.down.prevent="expanded = true; $nextTick(() => first?.focus())"
    >
      <span class="account-avatar" aria-hidden="true">{{ initials }}</span>
      <span class="account-info">
        <strong>{{ user.name }}</strong>
        <small>{{ user.username }}</small>
      </span>
      <AppIcon name="chevron" />
    </button>
    <div v-show="expanded" id="account-actions" class="account-actions">
      <button ref="first" type="button" @click="openPassword">
        <AppIcon name="password" />修改密码
      </button>
      <button type="button" @click="dismiss(); $emit('logout')">
        <AppIcon name="logout" />退出登录
      </button>
    </div>
  </div>
  <ChangePasswordDialog v-if="editing" @close="editing = false" />
</template>

<style scoped>
.account {
  position: relative;
  margin-left: auto;
  border-left: 1px solid #e8edf5;
  padding-left: 22px;
}
.account-trigger,
.account-actions button {
  display: flex;
  align-items: center;
  gap: 12px;
  background: transparent;
  color: #243653;
  text-align: left;
  font-size: 14px;
}
.account-trigger { padding: 2px 6px; }
.account-avatar {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: #f1ecfc;
  color: #8368b5;
  font-weight: 700;
}
.account-info { min-width: 0; max-width: min(24vw, 220px); }
.account-info > * { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.account-trigger .ui-icon { width: 15px; transform: rotate(90deg); }
.account-trigger[aria-expanded="true"] .ui-icon { transform: rotate(-90deg); }
.ui-icon { color: #8298bd; }
.account-actions {
  position: absolute;
  z-index: 30;
  top: calc(100% + 8px);
  right: 0;
  width: 188px;
  padding: 6px;
  background: #fff;
  border: 1px solid #e6ebf4;
  border-radius: 13px;
  box-shadow: 0 12px 36px #233b671a;
}
.account-actions button { width: 100%; padding: 11px 15px; }
.account-actions button:hover,
.account-trigger:hover { background: #f5f7fc; color: #3059bd; }
@media (max-width: 640px) {
  .account { padding-left: 8px; }
  .account-trigger { gap: 7px; font-size: 12px; padding: 3px; }
  .account-avatar { width: 32px; height: 32px; }
  .account-info { max-width: 21vw; }
}
</style>
