package com.getjobs.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MainActivityTest {
    @Test
    public void accessibilityIssueWinsWhenMessageAlsoContainsBoss() {
        assertEquals(MainActivity.PRIMARY_ACTION_ACCESSIBILITY,
                MainActivity.primaryActionForIssue("无障碍服务未开启，助手无法读取 BOSS 页面"));
        assertEquals(MainActivity.PRIMARY_ACTION_BOSS,
                MainActivity.primaryActionForIssue("尚未安装 BOSS 直聘"));
        assertEquals(MainActivity.PRIMARY_ACTION_CONFIG,
                MainActivity.primaryActionForIssue("AI 已开启，但 API Key 不完整"));
        assertEquals(MainActivity.PRIMARY_ACTION_START,
                MainActivity.primaryActionForIssue(""));
    }
}
