export const getToken = () => ''
export default async ({url,params}) => {
  if (url==='/model/list') return (await import('./models.js')).getModelLists()
  if (url!=='/chat/message/verify') throw new Error(url)
  window.lastVerification=params
  return {data:!window.revoked}
}
