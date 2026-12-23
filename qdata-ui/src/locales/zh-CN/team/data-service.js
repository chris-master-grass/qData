export default {
  document: "调用文档",
  token: "申请应用令牌",
  usage: "通过表单提交应用凭据，取响应顶层的 client_token。仅在可信客户端替换占位符，勿分享密钥或令牌。",
  request: "请求示例",
  response: "成功响应示例（模拟数据）",
  page: "pageNum 从 1 开始，pageSize 默认 20。调试页每页最多 100 条。",
  limits: "限流配置",
  notSet: "未配置",
  configured: "已配置，请向管理员确认实际生效规则。",
  errors: "业务码 200 表示成功，空列表表示无匹配数据。403 表示无权限，500 表示请求处理失败。请查看 msg 并检查令牌、参数格式和服务状态。",
  badFormat: "格式不正确，示例",
  badPage: "请检查页码和每页条数（1 至 100）"
}
