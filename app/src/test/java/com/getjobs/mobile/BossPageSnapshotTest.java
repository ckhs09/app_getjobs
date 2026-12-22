package com.getjobs.mobile;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.io.InputStream;

import javax.xml.parsers.DocumentBuilderFactory;

public class BossPageSnapshotTest {
    @Test
    public void searchInputSnapshotIsNotMistakenForJobResults() throws Exception {
        String text = loadText("boss-pages/search-input.xml");
        assertTrue(BossAccessibilityService.isSearchInputText(text));
        assertFalse(BossAccessibilityService.isSearchResultText(text));
        assertFalse(BossAccessibilityService.isSearchSortMenuText(text));
    }

    @Test
    public void searchResultFilterAndSortSnapshotsAreDistinct() throws Exception {
        String results = loadText("boss-pages/search-results.xml");
        String sortMenu = loadText("boss-pages/sort-menu.xml");
        String filter = loadText("boss-pages/native-filter.xml");

        assertTrue(BossAccessibilityService.isSearchResultText(results));
        assertFalse(BossAccessibilityService.isSearchInputText(results));
        assertFalse(BossAccessibilityService.isSearchSortMenuText(results));

        assertTrue(BossAccessibilityService.isSearchSortMenuText(sortMenu));
        assertFalse(BossAccessibilityService.isSearchResultText(sortMenu));

        assertTrue(BossAccessibilityService.isNativeFilterText(filter));
        assertFalse(BossAccessibilityService.isSearchResultText(filter));
    }

    @Test
    public void detailAndMainTabSnapshotsKeepTheirPageType() throws Exception {
        String detail = loadText("boss-pages/detail.xml");
        String main = loadText("boss-pages/main-tabs.xml");

        assertTrue(BossAccessibilityService.isDetailPageText(detail));
        assertFalse(BossAccessibilityService.isSearchResultText(detail));
        assertTrue(BossAccessibilityService.isBossMainTabPage(main));
        assertFalse(BossAccessibilityService.isDetailPageText(main));
    }

    @Test
    public void liveRoomSnapshotIsNotMistakenForJobList() {
        String live = "欢迎来到深圳乐有家控股集团张女士的直播间\n"
                + "在招职位·13\n"
                + "打个招呼吧\n"
                + "心动值 0";
        assertTrue(BossAccessibilityService.isBossLiveRoomText(live));
        assertTrue(BossAccessibilityService.isBossLiveRoomEntryText(live));
        assertFalse(BossAccessibilityService.isSearchResultText(live));
    }

    @Test
    public void liveRoomEntryCardIsSkippedWhileRealJobsStay() {
        assertTrue(BossAccessibilityService.isBossLiveRoomEntryText(
                "HR 直播间\n在招职位·13\n心动值 0"));
        assertFalse(BossAccessibilityService.isBossLiveRoomEntryText(
                "AI应用工程师\n杭州某某科技有限公司\n15-25K"));
        assertFalse(BossAccessibilityService.isBossLiveRoomEntryText(
                "校招专区关注"));
    }

    @Test
    public void securityJobBodyIsExcludedButActualOverlayStillStops() throws Exception {
        String job = loadSafetyText("boss-pages/detail-security-terms.xml");
        assertFalse(BossAccessibilityService.isHardStopPage(job));
        String dialog = loadSafetyText("boss-pages/detail-security-dialog.xml");
        assertTrue(BossAccessibilityService.isHardStopPage(dialog));
    }

    private static String loadSafetyText(String resource) throws Exception {
        try (InputStream stream = BossPageSnapshotTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalArgumentException("missing " + resource);
            Document document = DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(stream);
            StringBuilder text = new StringBuilder();
            appendSafetyText(document.getDocumentElement(), text);
            return text.toString();
        }
    }

    private static void appendSafetyText(org.w3c.dom.Element element, StringBuilder text) {
        if (BossAccessibilityService.isSafetyContentBody(element.getAttribute("resource-id"))) {
            return;
        }
        text.append(element.getAttribute("text")).append('\n');
        NodeList children = element.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof org.w3c.dom.Element) {
                appendSafetyText((org.w3c.dom.Element) children.item(i), text);
            }
        }
    }

    private static String loadText(String resource) throws Exception {
        try (InputStream stream = BossPageSnapshotTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalArgumentException("missing " + resource);
            Document document = DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder().parse(stream);
            NodeList nodes = document.getElementsByTagName("node");
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < nodes.getLength(); i++) {
                org.w3c.dom.Element node = (org.w3c.dom.Element) nodes.item(i);
                if (!node.getAttribute("text").isBlank()) {
                    text.append(node.getAttribute("text")).append('\n');
                }
            }
            return text.toString();
        }
    }
}
