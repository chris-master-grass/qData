import {reactive,ref} from 'vue'
const user=window.user=reactive({id:301,projectId:71})
const td=k=>({
 'meta.unreleased.structured.table.detail.version':'版本','meta.released.structured.table.tableName':'表名称',
 'meta.unreleased.structured.table.detail.updateType':'变更类型','meta.unreleased.structured.table.detail.updateMsg':'变更说明',
 'common.texts.createdBy':'执行人','common.texts.createdTime':'生成时间','common.texts.operation':'操作','common.button.details':'详情','ai.chat.visualization':'水位图','ai.chat.detailData':'观测明细','ai.chat.smartChart':'智能图表','ai.chat.newChat':'新对话','ai.chat.inputPlaceholder':'按站查询水位','ai.chat.send':'发送','ai.chat.stop':'停止','ai.chat.dataLabel':'平均水位','ai.chat.downloadChart':'下载图表','ai.chat.disclaimer':'请结合观测原始记录核对结果'}[k]||k.split('.').pop())
export const i18n={global:{t:td}}
export default ()=>Object.assign(user,{td,locale:ref('zh-CN')})
export const checkPermi=()=>true,getTablesByDataSourceId=async()=>({data:[]}),getModelLists=async()=>{
 if(user.projectId===72) return new Promise(resolve=>{
   window.lateModels=()=>resolve({code:200,data:[{id:9,name:'旧项目模型'}]})
 })
 if(user.projectId!==71) throw {code:403}
 return {code:200,data:[{id:8,name:'流域水文分析',platform:'OpenAI'}]}
}
export const ChatConversationApi={
 catalog:async()=>({data:[{id:'87',name:'河道监测',source:'7',sourceName:'青溪水文',definition:{
   tables:[{name:'river_day',label:'河道日测',fields:[{name:'level',label:'水位'}]},
           {name:'river_site',label:'测站',fields:[{name:'area',label:'所属分区'}]}],
   edges:[{id:'site',from:'river_day',to:'river_site',keys:[{left:'site',right:'site'},{left:'network',right:'network'}]}]
 }}]}),
 getChatConversationMy:async id=>({data:{id,datasourceId:12,title:'青溪流域每日水位',factTableName:'water_observation',dimensionTable:'[]'}})}
const history=[]
window.requests=[]
export const ChatMessageApi={
 getChatMessageListByConversationId:async id=>({data:structuredClone(history)}),
 sendChatMessageStream:async (id,content,controller,context,replyType,model,emit,err,close,key)=>{
   requests.push(key)
   const msg=JSON.parse(content).msg
   if(msg==='断线' && !window.retry){window.retry=true;throw new Error('disconnect')}
   const send={id:41,type:'1',content},receive={id:42,type:'2',replyType,content:JSON.stringify(window.result)}
   const push=data=>emit({data:JSON.stringify({code:200,data})})
   push({send,receive:{content:'loading',type:2,replyType}})
   push({delta:'分析站点水位'})
   await new Promise(r=>setTimeout(r,msg==='取消'?900:70))
   if(controller.signal.aborted)return
   history.push(send,receive)
   push({receive})
   close()
 }
}
export const listTableVersions=async()=>({data:{total:2,rows:[{id:71002,tableId:9101,complete:true,version:'B',snapshotSize:3,tableName:'station'},{id:71001,tableId:9101,complete:true,version:'A',snapshotSize:3,tableName:'station'}]}})
export const compareVersions=async()=>({data:{base:{version:'A',snapshotSize:3},target:{version:'B',snapshotSize:3},changes:window.changes}}),snapshotColumns=()=>{},updateTableStatus=()=>{}
