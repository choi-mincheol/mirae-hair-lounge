package com.hairlounge.mirae.domain.customer.mapper;

import com.hairlounge.mirae.global.util.Masking;

/**
 * 거래처 등록 파라미터. ({@link CustomerMapper#insert}, T04-01)
 *
 * <p>record 가 아닌 일반 클래스인 이유: 등록 후 DB 가 만든 거래처 ID(IDENTITY)를 MyBatis 가 {@link #setCustomerId} 로
 * 채워 넣어야 하기 때문이다 (useGeneratedKeys — 본보기 {@code ProductInsertParam}). 나머지 값은 생성자에서만 받는다.
 * 값은 서비스가 정리한 뒤의 것이다 — 앞뒤 공백 제거, 빈 값은 null, 전화·사업자번호·우편번호는 숫자만.</p>
 */
public class CustomerInsertParam {

    private final String customerCode;
    private final String salonName;
    private final String ownerName;
    private final String ownerPhone;
    private final String salonTel;
    private final String businessNo;
    private final String zipCode;
    private final String address;
    private final String addressDetail;
    private final String region;
    private final String memo;
    private final long createdBy;

    /** 등록 후 MyBatis 가 채우는 거래처 ID */
    private Long customerId;

    /**
     * @param customerCode 채번한 거래처 코드 ({@code C-0001})
     * @param createdBy    등록자 user_id
     */
    public CustomerInsertParam(String customerCode, String salonName, String ownerName, String ownerPhone, String salonTel,
                               String businessNo, String zipCode, String address, String addressDetail, String region,
                               String memo, long createdBy) {
        this.customerCode = customerCode;
        this.salonName = salonName;
        this.ownerName = ownerName;
        this.ownerPhone = ownerPhone;
        this.salonTel = salonTel;
        this.businessNo = businessNo;
        this.zipCode = zipCode;
        this.address = address;
        this.addressDetail = addressDetail;
        this.region = region;
        this.memo = memo;
        this.createdBy = createdBy;
    }

    public String getCustomerCode() {
        return customerCode;
    }

    public String getSalonName() {
        return salonName;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getOwnerPhone() {
        return ownerPhone;
    }

    public String getSalonTel() {
        return salonTel;
    }

    public String getBusinessNo() {
        return businessNo;
    }

    public String getZipCode() {
        return zipCode;
    }

    public String getAddress() {
        return address;
    }

    public String getAddressDetail() {
        return addressDetail;
    }

    public String getRegion() {
        return region;
    }

    public String getMemo() {
        return memo;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    /** 로그에 찍혀도 개인정보 원문이 남지 않게 (ISMS L-4) */
    @Override
    public String toString() {
        return "CustomerInsertParam[customerCode=" + customerCode + ", salonName=" + salonName
                + ", ownerName=" + Masking.name(ownerName) + ", ownerPhone=" + Masking.phone(ownerPhone) + "]";
    }
}
