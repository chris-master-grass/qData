import {reactive,h} from 'vue'
import trends from './trends.json'
const actor=window.actor=reactive({id:301,nickName:'林澄',projectId:71,projectCode:'BASIN-NORTH',permissions:['*:*:*']})
export default function mock(props){return props?h("div"):actor}
export const listNotice=async()=>({rows:[]}), timeAgo=()=>'', useTimeGreeting=()=>({greeting:'您好',message:'青溪流域监测中心'}),loginOut=()=>{}
export async function getDashboard(project){
 if(project===72)await new Promise(r=>setTimeout(r,600))
 if(project===75)throw {code:'ECONNABORTED'}
 if(project===76)throw {response:{status:403}}
 return {data:{...trends,updatedAt:'2026-12-03T22:00:00',
   monitors:{database:{state:'ok',data:{positive:3,negative:0}}},totals:Object.fromEntries(
   ['integration','development','job','asset','api'].map((k,i)=>[k,{state:'ok',data:{total:(project===71?[14,2,2,14,3]:project===72?[1,0,0,14,3]:[0,0,0,0,0])[i],recent:0,previous:0}}]))}}
}
