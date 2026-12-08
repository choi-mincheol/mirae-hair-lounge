-- =====================================================================
-- V7: 감사 로그 테이블 (T08-01, 2026-12-08 승인)
--
-- 설계: docs/08-table-spec.md 12장, 테이블 명세·DDL 문서: docs/tables/audit_log.md, 기능: docs/menus/M09-system.md (F-SYS-01)
-- 원칙
--   - 중요 행위(사용자 관리, 개인정보 원문 조회, 판매 등)를 "누가·언제·어디서·무엇을·어떻게" 남긴다 (ISMS L-2)
--   - 앱 계정은 조회·등록만 — 수정·삭제 권한 회수 (위변조 방지, ISMS L-3). 3년 경과분 정리는 mirae_owner 운영 작업으로
--   - user_id 는 FK 없음: 로그는 사용자 상태와 무관하게 보존한다. login_id 는 기록 시점 값(스냅샷)
--   - detail 은 대상 식별 정보와 바뀐 항목의 변경 전·후만 JSON 객체로. 개인정보는 마스킹, 비밀번호·해시·토큰은 넣지 않는다
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 기본 권한으로 받은 뒤 아래에서 UPDATE·DELETE 를 회수한다.
-- =====================================================================

CREATE TABLE audit_log (
    audit_id    BIGINT       GENERATED ALWAYS AS IDENTITY,
    user_id     BIGINT,
    login_id    VARCHAR(20),
    action      VARCHAR(30)  NOT NULL,
    target_type VARCHAR(30)  NOT NULL,
    target_id   BIGINT,
    detail      JSONB,
    client_ip   VARCHAR(45),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_audit_log PRIMARY KEY (audit_id),
    CONSTRAINT ck_audit_log_action
        CHECK (action IN ('CREATE', 'UPDATE', 'DELETE', 'CONFIRM', 'CANCEL', 'ADJUST', 'UNLOCK', 'RESET_PASSWORD',
                          'CHANGE_ROLE', 'CHANGE_PASSWORD', 'VIEW_PERSONAL_INFO', 'DOWNLOAD', 'PURGE_LOG')),
    CONSTRAINT ck_audit_log_target_type
        CHECK (target_type IN ('USER', 'CUSTOMER', 'SALES_ORDER', 'PRODUCT_CATEGORY', 'PRODUCT', 'PRODUCT_SKU',
                               'INVENTORY', 'AUDIT_LOG', 'LOGIN_HISTORY')),
    CONSTRAINT ck_audit_log_detail CHECK (detail IS NULL OR jsonb_typeof(detail) = 'object')
);

CREATE INDEX idx_audit_log_created ON audit_log (created_at);
CREATE INDEX idx_audit_log_target ON audit_log (target_type, target_id);
CREATE INDEX idx_audit_log_user ON audit_log (user_id, created_at DESC);

COMMENT ON TABLE audit_log IS '감사 로그 (로그). 3년 보관, 앱 계정은 조회·등록만 가능';
COMMENT ON COLUMN audit_log.audit_id IS '감사 로그 ID';
COMMENT ON COLUMN audit_log.user_id IS '행위자 사용자 ID (시스템 작업 시 NULL, FK 없음)';
COMMENT ON COLUMN audit_log.login_id IS '행위자 아이디 스냅샷 (기록 시점 값)';
COMMENT ON COLUMN audit_log.action IS '행위: CREATE, UPDATE, DELETE, CONFIRM, CANCEL, ADJUST, UNLOCK, RESET_PASSWORD, CHANGE_ROLE, CHANGE_PASSWORD, VIEW_PERSONAL_INFO, DOWNLOAD, PURGE_LOG';
COMMENT ON COLUMN audit_log.target_type IS '대상 종류: USER, CUSTOMER, SALES_ORDER, PRODUCT_CATEGORY, PRODUCT, PRODUCT_SKU, INVENTORY, AUDIT_LOG, LOGIN_HISTORY';
COMMENT ON COLUMN audit_log.target_id IS '대상 ID';
COMMENT ON COLUMN audit_log.detail IS '상세 (JSON 객체) — 대상 식별 정보, 바뀐 항목의 변경 전·후. 개인정보는 마스킹, 비밀번호·해시·토큰 저장 금지';
COMMENT ON COLUMN audit_log.client_ip IS '요청 IP (IPv6 최대 45자, 요청 밖 작업은 NULL)';
COMMENT ON COLUMN audit_log.created_at IS '발생 일시';

-- 로그 위변조 방지 (ISMS L-3): 앱 계정은 감사 로그를 수정·삭제할 수 없다 (조회·등록만)
-- V1 의 기본 권한으로 받은 UPDATE, DELETE 를 회수한다. 보관기간(3년) 경과분 정리는 mirae_owner 권한의 운영 작업으로 한다
REVOKE UPDATE, DELETE ON audit_log FROM ${appUser};
