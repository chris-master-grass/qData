import tech.qiantong.qdata.common.database.utils.AesEncryptUtil;

/** Used by the isolated release rehearsal. The value is never printed to the run log. */
class ReaderConfig {
    public static void main(String[] args) throws Exception {
        System.out.println(AesEncryptUtil.encrypt(System.getenv("QA_READER_PASSWORD")));
    }
}
