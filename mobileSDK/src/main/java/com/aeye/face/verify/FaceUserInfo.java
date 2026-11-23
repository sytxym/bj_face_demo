package com.aeye.face.verify;

import android.text.TextUtils;

import org.json.JSONObject;

/**
 * 用户基本信息：确认页四项（姓名/证件类型/证件号码/国家）优先用活体配置接口 {@code userInfo}；
 * 空缺再用外部业务 App 传入。userId / busId / openId 仍优先业务 App。
 * <p>与「SDK 配置信息」（活体检测方式、动作配置等，见
 * {@link com.aeye.face.config.FaceActionOptions}）分开管理：本类只承载身份字段。</p>
 */
public final class FaceUserInfo {

    /** 姓名 */
    private final String certName;
    /** 证件类型编码，提交核验仍用这个字段 */
    private final String certType;
    /** 证件类型中文名，仅确认页展示 */
    private final String certTypeName;
    /** 证件号码 */
    private final String certNo;
    /** 国家编码，提交核验使用，不用于确认页显示 */
    private final String country;
    /** 国家（地区）名称，仅确认页展示 */
    private final String countryName;
    /** 用户 ID */
    private final String userId;
    /** 业务侧唯一 ID */
    private final String busId;
    /** 微信/支付宝用户 openId，查询核验结果时可选透传 */
    private final String openId;

    private FaceUserInfo(Builder b) {
        this.certName = b.certName;
        this.certType = b.certType;
        this.certTypeName = b.certTypeName;
        this.certNo = b.certNo;
        this.country = b.country;
        this.countryName = b.countryName;
        this.userId = b.userId;
        this.busId = b.busId;
        this.openId = b.openId;
    }

    public String getCertName() {
        return certName;
    }

    public String getCertType() {
        return certType;
    }

    public String getCertTypeName() {
        return certTypeName;
    }

    public String getCertNo() {
        return certNo;
    }

    public String getCountry() {
        return country;
    }

    public String getCountryName() {
        return countryName;
    }

    public String getUserId() {
        return userId;
    }

    public String getBusId() {
        return busId;
    }

    public String getOpenId() {
        return openId;
    }

    /** 解析配置接口 {@code userInfo} 节点。 */
    public static FaceUserInfo fromJson(JSONObject json) {
        if (json == null) {
            return null;
        }
        FaceUserInfo info = new Builder()
                .certName(optTrim(json, "certName"))
                .certType(optTrim(json, "certType"))
                .certTypeName(optTrim(json, "certTypeName"))
                .certNo(optTrim(json, "certNo"))
                .country(optTrim(json, "country"))
                .countryName(optTrim(json, "countryName"))
                .userId(optTrim(json, "userId"))
                .busId(optTrim(json, "busId"))
                .openId(optTrim(json, "openId"))
                .build();
        return info.hasIdentityOrAccount() ? info : null;
    }

    /**
     * 确认页/会话用：姓名、证件类型、证件号码、国家优先接口 {@code userInfo}，空缺再用业务 App；
     * userId / busId / openId 仍优先业务 App。
     */
    public static FaceUserInfo mergePreferHost(FaceUserInfo host, FaceUserInfo api) {
        if (api == null) {
            return host;
        }
        if (host == null) {
            return api;
        }
        return new Builder()
                .certName(firstNonEmpty(api.certName, host.certName))
                .certType(firstNonEmpty(api.certType, host.certType))
                .certTypeName(firstNonEmpty(api.certTypeName, host.certTypeName))
                .certNo(firstNonEmpty(api.certNo, host.certNo))
                .country(firstNonEmpty(api.country, host.country))
                .countryName(firstNonEmpty(api.countryName, host.countryName))
                .userId(firstNonEmpty(host.userId, api.userId))
                .busId(firstNonEmpty(host.busId, api.busId))
                .openId(firstNonEmpty(host.openId, api.openId))
                .build();
    }

    private boolean hasIdentityOrAccount() {
        return !TextUtils.isEmpty(certName)
                || !TextUtils.isEmpty(certType)
                || !TextUtils.isEmpty(certTypeName)
                || !TextUtils.isEmpty(certNo)
                || !TextUtils.isEmpty(country)
                || !TextUtils.isEmpty(countryName)
                || !TextUtils.isEmpty(userId)
                || !TextUtils.isEmpty(busId)
                || !TextUtils.isEmpty(openId);
    }

    private static String optTrim(JSONObject json, String key) {
        if (json == null || !json.has(key) || json.isNull(key)) {
            return null;
        }
        String value = json.optString(key, null);
        if (TextUtils.isEmpty(value) || "null".equalsIgnoreCase(value.trim())) {
            return null;
        }
        return value.trim();
    }

    private static String firstNonEmpty(String primary, String fallback) {
        return TextUtils.isEmpty(primary) ? fallback : primary;
    }

    public static final class Builder {
        private String certName;
        private String certType;
        private String certTypeName;
        private String certNo;
        private String country;
        private String countryName;
        private String userId;
        private String busId;
        private String openId;

        public Builder certName(String certName) {
            this.certName = certName;
            return this;
        }

        public Builder certType(String certType) {
            this.certType = certType;
            return this;
        }

        public Builder certTypeName(String certTypeName) {
            this.certTypeName = certTypeName;
            return this;
        }

        public Builder certNo(String certNo) {
            this.certNo = certNo;
            return this;
        }

        public Builder country(String country) {
            this.country = country;
            return this;
        }

        public Builder countryName(String countryName) {
            this.countryName = countryName;
            return this;
        }

        public Builder userId(String userId) {
            this.userId = userId;
            return this;
        }

        public Builder busId(String busId) {
            this.busId = busId;
            return this;
        }

        public Builder openId(String openId) {
            this.openId = openId;
            return this;
        }

        public FaceUserInfo build() {
            return new FaceUserInfo(this);
        }
    }
}
