package com.lichader.hipdanext.ui;

/**
 * arguments for start fragments
 */
public class FragmentArgs {

    public final static int TYPE_FORUM = 0;
    public final static int TYPE_THREAD = 1;
    public final static int TYPE_USER_INFO = 2;
    public final static int TYPE_SMS = 3;
    public final static int TYPE_THREAD_NOTIFY = 4;
    public final static int TYPE_SMS_DETAIL = 5;
    public final static int TYPE_SEARCH = 6;
    public final static int TYPE_FAVORITE = 7;
    public final static int TYPE_NEW_THREAD = 8;
    public final static int TYPE_NEW_POSTS = 9;

    private int type;
    private int fid;
    private String tid;
    private String postId;
    private int page;
    private int floor;
    private String uid;
    private String username;
    private boolean skipEnterAnim;
    private String parentId;

    public int getFid() {
        return fid;
    }

    public void setFid(int fid) {
        this.fid = fid;
    }

    public String getTid() {
        return tid;
    }

    public void setTid(String tid) {
        this.tid = tid;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getFloor() {
        return floor;
    }

    public void setFloor(int floor) {
        this.floor = floor;
    }

    public int getType() {
        return type;
    }

    /** Whether this is a page of the main screen: 消息 on either list, 收藏, 今日新帖 or the search. */
    public boolean isMainScreenPage() {
        return type == TYPE_SMS || type == TYPE_THREAD_NOTIFY || type == TYPE_FAVORITE
                || type == TYPE_NEW_POSTS || type == TYPE_SEARCH;
    }

    public void setType(int type) {
        this.type = type;
    }

    public String getPostId() {
        return postId;
    }

    public void setPostId(String postId) {
        this.postId = postId;
    }

    public String getUid() {
        return uid;
    }

    public void setUid(String uid) {
        this.uid = uid;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public boolean isSkipEnterAnim() {
        return skipEnterAnim;
    }

    public void setSkipEnterAnim(boolean skipEnterAnim) {
        this.skipEnterAnim = skipEnterAnim;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }
}
