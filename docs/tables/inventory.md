# inventory — 현재고

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 현재고 |
| 스키마 | `mirae` |
| 마이그레이션 | `V5__create_inventory.sql` (T05-01, 2026-12-03) |
| 관련 기능 | F-INV-01 재고 현황 — `docs/menus/M06-inventory.md` |
| 역할 | **옵션(SKU)당 1행, 현재고의 단일 원천**. 옵션을 만들 때 같은 트랜잭션에서 수량 0 으로 생성 (`InventoryCommandService.openStock`) |
| Java | `domain/inventory` (T05-01) |
| 삭제 정책 | 삭제하지 않음 (옵션은 논리 삭제라 재고 행도 남는다) |
| 변경 절차 | `SELECT … FOR UPDATE` 로 행 잠금 → 검증 → `UPDATE` + `inventory_transaction` INSERT (한 트랜잭션). 여러 옵션은 `sku_id` 오름차순으로 잠근다 (교착 방지) |
| 기존 데이터 | V5 가 그 전에 등록된 모든 옵션(삭제된 옵션 포함)에 수량 0 행을 만든다 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `sku_id` | BIGINT | N | | 옵션 ID (PK, FK → `product_sku`) |
| 2 | `quantity` | INTEGER | N | `0` | 현재고 (음수 불가) |
| 3 | `last_inbound_at` | TIMESTAMPTZ | Y | | 최근 입고 일시 (화면 표시용) |
| 4 | `updated_at` | TIMESTAMPTZ | N | `now()` | 최근 변동 일시 |
| 5 | `updated_by` | BIGINT | Y | | 최근 변동자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_inventory` | PK | `sku_id` (옵션당 1행) |
| `fk_inventory_sku` | FK | `sku_id` → `product_sku` |
| `ck_inventory_quantity` | CHECK | `quantity >= 0` — 동시 출고가 앱 검사를 지나쳐도 DB 가 음수 재고를 막는다 |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_inventory` | (`sku_id`) | PK, 옵션별 재고 조회·잠금 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE inventory (
    sku_id          BIGINT      NOT NULL,
    quantity        INTEGER     NOT NULL DEFAULT 0,
    last_inbound_at TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by      BIGINT,
    CONSTRAINT pk_inventory PRIMARY KEY (sku_id),
    CONSTRAINT fk_inventory_sku FOREIGN KEY (sku_id) REFERENCES product_sku (sku_id),
    CONSTRAINT ck_inventory_quantity CHECK (quantity >= 0)
);

COMMENT ON TABLE inventory IS '현재고 (옵션당 1행, 현재고의 단일 원천). 변경은 행 잠금 후 이력과 같은 트랜잭션에서';
COMMENT ON COLUMN inventory.sku_id IS '옵션 ID (재고 단위)';
COMMENT ON COLUMN inventory.quantity IS '현재고 (음수 불가)';
COMMENT ON COLUMN inventory.last_inbound_at IS '최근 입고 일시 (화면 표시용)';
COMMENT ON COLUMN inventory.updated_at IS '최근 변동 일시';
COMMENT ON COLUMN inventory.updated_by IS '최근 변동자 user_id';

-- 기존 옵션의 재고 행 (V5 에서 한 번)
INSERT INTO inventory (sku_id, quantity)
SELECT sku_id, 0
  FROM product_sku;
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 (옵션 단위 재고, 기존 옵션 재고 행 채움) | T05-01 |
