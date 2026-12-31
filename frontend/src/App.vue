<template>
  <router-view v-slot="{ Component, route }">
    <AppLayout v-if="route.meta.layout === 'app'"><component :is="Component" /></AppLayout>
    <component :is="Component" v-else :key="route.name === 'TeamDetail' ? route.params.id : undefined" />
  </router-view>
</template>

<script setup>
import AppLayout from '@/layouts/AppLayout.vue'
</script>

<style>
html,
body {
  margin: 0;
  padding: 0;
}
</style>
