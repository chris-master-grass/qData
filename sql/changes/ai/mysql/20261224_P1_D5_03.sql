-- Old messages have no request ID. Concurrent duplicate questions cannot commit two pairs.
ALTER TABLE ai_chat_message
 ADD COLUMN question_key VARCHAR(36) GENERATED ALWAYS AS
 (CASE WHEN type='1' AND JSON_VALID(content) THEN LEFT(JSON_UNQUOTE(JSON_EXTRACT(content,'$.requestId')),36) END) STORED,
 ADD UNIQUE INDEX uq_ai_question(user_id,conversation_id,question_key);
