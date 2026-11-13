package com.tdy.domain.notification.dto;

/** push_subscriptions 한 행. 브라우저 PushSubscription.toJSON() 의 endpoint / keys.p256dh / keys.auth */
public class PushSubscription {
    private Long id;
    private Long userId;
    private String endpoint;
    private String p256dh;
    private String auth;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getEndpoint() { return endpoint; }
    public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    public String getP256dh() { return p256dh; }
    public void setP256dh(String p256dh) { this.p256dh = p256dh; }
    public String getAuth() { return auth; }
    public void setAuth(String auth) { this.auth = auth; }
}
