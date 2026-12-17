import './assets/main.css'

import { createApp } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import router, { setupUnauthorizedRedirect } from './router'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)

// 綁定 API Client 全域 401 攔截回呼：Session 過期或遭停權時清空狀態並導回登入頁
setupUnauthorizedRedirect(router, pinia)

app.mount('#app')
