<template>
  <router-view :key="$route.name === 'TeamDetail' ? $route.params.id : undefined" />
</template>

<style>
html,
body {
  margin: 0;
  padding: 0;
}
</style>
