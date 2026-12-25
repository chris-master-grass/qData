import vue from '@vitejs/plugin-vue'
import path from 'node:path'
import AutoImport from 'unplugin-auto-import/vite'
export default {cacheDir:'.vite3', optimizeDeps:{entries:[],include:['vue','vue-router','element-plus','@element-plus/icons-vue','@vueuse/core','echarts','file-saver']},
resolve:{alias:[
{find:'@/api/ai/chat/message',replacement:path.resolve('src/api/ai/chat/message.js')},
{find:/^@\/utils\/(requestAi\.js|auth)$/,replacement:path.resolve('access.js')},
{find:/^@(\/api\/.*|\/utils\/permission|\/plugins\/vueI18n|\/composables\/useDefaultLang|\/store\/system\/user)$/,replacement:path.resolve('models.js')},
{find:/^(?:@\/components\/.*|\.\/components\/conversation\/ConversationList\.vue)$/,replacement:path.resolve('Empty.vue')},
{find:'@',replacement:path.resolve('src')}]},plugins:[vue(),AutoImport({imports:['vue','vue-router'],dts:false})]}
