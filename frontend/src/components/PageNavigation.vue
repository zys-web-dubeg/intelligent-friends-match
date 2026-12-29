<template>
  <nav class="page-navigation" aria-label="页面导航">
    <RouterLink class="back-link" :to="backTo">
      <i class="fa-solid fa-arrow-left" aria-hidden="true"></i>
      <span>{{ backLabel }}</span>
    </RouterLink>
    <RouterLink v-if="backTo !== '/home'" class="home-link" to="/home">
      <i class="fa-solid fa-house" aria-hidden="true"></i>
      <span>返回工作台</span>
    </RouterLink>
  </nav>
</template>

<script setup>
defineProps({
  backTo: { type: String, default: '/home' },
  backLabel: { type: String, default: '返回工作台' },
})
</script>

<style scoped>
.page-navigation {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.page-navigation a {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  box-sizing: border-box;
  min-height: 44px;
  padding: 10px 14px;
  border-radius: 10px;
  color: #94a3b8;
  font-size: 14px;
  line-height: 22px;
  text-decoration: none;
  transition: background-color 0.2s ease, color 0.2s ease;
}

.back-link {
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.1);
}

.page-navigation a:hover {
  background: rgba(255, 255, 255, 0.12);
  color: #f1f5f9;
}

.page-navigation a:focus-visible {
  outline: 2px solid #38bdf8;
  outline-offset: 3px;
}
</style>
