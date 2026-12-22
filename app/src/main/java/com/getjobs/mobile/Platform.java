package com.getjobs.mobile;

enum Platform {
    BOSS("BOSS直聘", "com.hpbr.bosszhipin", true),
    LIEPIN("猎聘", "com.liepin.macaw", false),
    ZHILIAN("智联招聘", "com.zhaopin.social", false),
    JOB51("51job", "com.51job.android", false);

    final String displayName;
    final String packageName;
    final boolean implemented;

    Platform(String displayName, String packageName, boolean implemented) {
        this.displayName = displayName;
        this.packageName = packageName;
        this.implemented = implemented;
    }

    String menuLabel() {
        return displayName + (implemented ? "（可使用）" : "（待接入）");
    }

    static Platform fromName(String name) {
        if (name != null) {
            for (Platform platform : values()) {
                if (platform.name().equals(name)) return platform;
            }
        }
        return BOSS;
    }
}
