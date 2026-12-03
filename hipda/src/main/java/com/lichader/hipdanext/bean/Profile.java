package com.lichader.hipdanext.bean;

/**
 * A saved account, for switching accounts. It holds no password or security answer (#4): Gson ignores the ones
 * that older versions saved, and saving the accounts again leaves them out.
 */
public class Profile {

    private String username;
    private String uid;
    private String secQuestion;
    private long lastLogin;

    public Profile(String username, String uid, String secQuestion) {
        this.username = username;
        this.uid = uid;
        this.secQuestion = secQuestion;
        lastLogin = System.currentTimeMillis();
    }

    public String getUsername() {
        return username;
    }

    public String getUid() {
        return uid;
    }

    public String getSecQuestion() {
        return secQuestion;
    }

    public long getLastLogin() {
        return lastLogin;
    }

    public void updateLastLoginTime() {
        this.lastLogin = System.currentTimeMillis();
    }
}
