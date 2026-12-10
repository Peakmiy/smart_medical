import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import 'element-plus/dist/index.css'
import './styles/theme.css'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import { Button, NavBar, Tabbar, TabbarItem, Field, CellGroup, Cell, Form, Swipe, SwipeItem, Grid, GridItem, Divider, Tag, Card, Dialog, Tabs, Tab, Pagination, RadioGroup, Radio, Empty, Loading, Popup, Icon } from 'vant'
import 'vant/lib/index.css'
import App from './App.vue'
import router from './router'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.use(Button).use(NavBar).use(Tabbar).use(TabbarItem).use(Field).use(CellGroup).use(Cell).use(Form)
app.use(Swipe).use(SwipeItem).use(Grid).use(GridItem).use(Divider).use(Tag).use(Card).use(Dialog)
app.use(Tabs).use(Tab).use(Pagination).use(RadioGroup).use(Radio).use(Empty).use(Loading).use(Popup).use(Icon)
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component)
}
app.mount('#app')
