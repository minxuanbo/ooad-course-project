<script setup>
import Overview from './Overview.vue'
import { canRoute } from '../api.js'
import { canOpenWorkspace, overviewWorkspace } from '../lib/workspaces.js'
</script>
<template>
  <Overview v-if="canOpenWorkspace(overviewWorkspace, canRoute)" />
  <section v-else class="card panel">
    <h2>已进入权限管理工作区</h2>
    <p class="muted">请从获准的菜单进入相应功能。当前账号没有范围总览权限。</p>
  </section>
</template>
