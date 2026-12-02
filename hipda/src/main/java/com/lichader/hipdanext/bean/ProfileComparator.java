package com.lichader.hipdanext.bean;

import java.util.Comparator;
import java.util.Map;

public class ProfileComparator implements Comparator<String> {
    Map<String, Profile> base;

    public ProfileComparator(Map<String, Profile> base) {
        this.base = base;
    }

    /** The latest login first; the key breaks ties, so a key compares equal only to itself (TD-11). */
    public int compare(String a, String b) {
        int byLogin = Long.compare(base.get(b).getLastLogin(), base.get(a).getLastLogin());
        return byLogin != 0 ? byLogin : a.compareTo(b);
    }
}