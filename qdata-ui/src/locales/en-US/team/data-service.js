export default {
  document: "API guide",
  token: "Request a client token",
  usage: "Submit credentials as form data and use the top-level client_token. Replace placeholders only in a trusted client. Never share secrets or tokens.",
  request: "Example request",
  response: "Example success response (sample data)",
  page: "pageNum starts at 1. pageSize defaults to 20. The test page allows up to 100 rows.",
  limits: "Rate limit settings",
  notSet: "Not configured",
  configured: "Configured. Confirm enforcement with the administrator.",
  errors: "Business code 200 means success. An empty list means no matches. 403 means access denied and 500 means processing failed. Check msg, the token, input format and service status.",
  badFormat: "Invalid format. Example",
  badPage: "Check the page number and page size (1–100)"
}
