import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import './assets/main.css'

import ElementPlus, { ElMessage } from 'element-plus'
import zhTw from 'element-plus/es/locale/lang/zh-tw'
import { createApp } from 'vue'
import { createPinia } from 'pinia'

import { registerErrorNotifier } from '@/api/client'
import App from './App.vue'
import router, { setupUnauthorizedRedirect } from './router'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(ElementPlus, { locale: zhTw })

// 綁定 API Client 全域錯誤提示（遵循 ADR-005：403/404/500、逾時、斷網與未靜音業務錯誤自動彈出 Toast）
registerErrorNotifier((error) => {
  ElMessage.error(error.message)
})

// 綁定 API Client 全域 401 攔截回呼：Session 過期或遭停權時清空狀態並導回登入頁
setupUnauthorizedRedirect(router, pinia)

app.mount('#app')
