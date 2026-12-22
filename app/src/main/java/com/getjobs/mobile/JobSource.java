package com.getjobs.mobile;

enum JobSource {
    HOME_RECOMMEND("首页推荐"),
    HOME_LATEST("首页最新"),
    SEARCH("关键词搜索"),
    RECOMMEND_AND_SEARCH("首页推荐后搜索");

    final String label;

    JobSource(String label) {
        this.label = label;
    }

    static JobSource fromName(String name) {
        if (name != null) {
            for (JobSource source : values()) {
                if (source.name().equals(name)) return source;
            }
        }
        return RECOMMEND_AND_SEARCH;
    }
}
