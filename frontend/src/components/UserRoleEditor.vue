<script setup>
import { canRoute } from '../api.js'
import { canEditUserRoles, canReadUserRoleCandidates } from '../lib/presentation.js'
import CollectionEditor from './CollectionEditor.vue'

defineProps({ user: { type: Object, required: true } })
defineEmits(['close', 'saved', 'invalidated'])
</script>

<template>
  <CollectionEditor
    :title="user.name + ' · 当前角色'"
    kind="roles"
    :read-path="`/users/${user.id}/roles`"
    :save-path="`/users/${user.id}/roles`"
    :readonly="!canEditUserRoles(user, canRoute)"
    :browse-readonly="canReadUserRoleCandidates(user, canRoute)"
    @close="$emit('close')"
    @saved="$emit('saved')"
    @invalidated="$emit('invalidated')"
  />
</template>
