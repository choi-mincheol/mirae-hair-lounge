# doc_sequence — 문서번호 채번

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 문서번호 채번 |
| 스키마 | `mirae` |
| 마이그레이션 | `V6__create_sales_order.sql` (T06-01, 2026-12-08) |
| 관련 기능 | F-SAL-01 판매 등록 (판매번호) — `docs/menus/M05-sales.md` |
| 역할 | 문서 종류 + 일자별 마지막 번호. 판매번호 `SO-yyyyMMdd-0001` 처럼 **날짜마다 1부터 다시 시작하는 번호**를 발급 |
| Java | `domain/sales/mapper/DocSequenceMapper#next` (T06-01) |
| 채번 방식 | `INSERT … ON CONFLICT (seq_type, seq_date) DO UPDATE SET last_value = last_value + 1 RETURNING last_value` **한 문장** — 동시 요청에도 번호가 겹치지 않는다. 판매 등록이 롤백되면 그 번호는 비고 다시 쓰지 않는다 |
| 삭제 정책 | 삭제하지 않음 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `seq_type` | VARCHAR(20) | N | | 문서 종류 `SALES_ORDER` (PK 1) — 수금 등은 추가 시 CHECK 확장 |
| 2 | `seq_date` | DATE | N | | 기준 일자 (PK 2) — 판매는 판매일 |
| 3 | `last_value` | INTEGER | N | | 마지막 발급 번호 (1 이상) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_doc_sequence` | PK | (`seq_type`, `seq_date`) — 종류·일자별 1행 (upsert 충돌 대상) |
| `ck_doc_sequence_seq_type` | CHECK | `SALES_ORDER` — Java `DocSequenceType` 과 같음 |
| `ck_doc_sequence_last_value` | CHECK | `last_value >= 1` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_doc_sequence` | (`seq_type`, `seq_date`) | PK, 채번 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE doc_sequence (
    seq_type   VARCHAR(20) NOT NULL,
    seq_date   DATE        NOT NULL,
    last_value INTEGER     NOT NULL,
    CONSTRAINT pk_doc_sequence PRIMARY KEY (seq_type, seq_date),
    CONSTRAINT ck_doc_sequence_seq_type CHECK (seq_type IN ('SALES_ORDER')),
    CONSTRAINT ck_doc_sequence_last_value CHECK (last_value >= 1)
);

COMMENT ON TABLE doc_sequence IS '문서번호 채번 (문서 종류 + 일자별 마지막 번호). 채번은 upsert 한 문장으로 원자적 처리';
COMMENT ON COLUMN doc_sequence.seq_type IS '문서 종류: SALES_ORDER(판매) — 수금 등은 추가 시 CHECK 확장';
COMMENT ON COLUMN doc_sequence.seq_date IS '기준 일자 (판매는 판매일)';
COMMENT ON COLUMN doc_sequence.last_value IS '마지막 발급 번호';
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-08 | 최초 생성 (판매번호 채번) | T06-01 |
