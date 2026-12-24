import vue from '@vitejs/plugin-vue'
import path from 'node:path'
export default {optimizeDeps:{entries:[],include:['vue','vue-router','element-plus','@element-plus/icons-vue','vue-i18n','echarts']},cacheDir:'./.probe',resolve:{alias:[
 {find:/^@\/(api\/.*|store\/system\/.*|components\/.*|utils\/time|composables\/useTimeGreeting)$/,replacement:path.resolve('mock.js')},
 {find:'@',replacement:path.resolve('src')}]},plugins:[vue()]}
