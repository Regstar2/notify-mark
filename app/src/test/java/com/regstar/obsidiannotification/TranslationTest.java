package com.regstar.obsidiannotification;

import static org.junit.Assert.*;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public class TranslationTest {
    private static final Pattern ARG = Pattern.compile("%(?:[0-9]+\\$)?[sd%]");

    @Test public void englishResourcesMatchDefaultKeysAndArguments() throws Exception {
        Map<String, List<String>> defaults = read("values");
        assertFalse(defaults.isEmpty());
        assertEquals(defaults, read("values-en"));
    }

    private Map<String, List<String>> read(String dir) throws Exception {
        Map<String, List<String>> result = new TreeMap<>();
        File root = new File("src/main/res/" + dir);
        if (!root.isDirectory()) root = new File("app/src/main/res/" + dir);
        File[] files = root.listFiles((parent, name) -> name.endsWith(".xml"));
        assertNotNull(files);
        for (File file : files) {
            NodeList entries = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(file).getDocumentElement().getChildNodes();
            for (int i = 0; i < entries.getLength(); i++) {
                if (!(entries.item(i) instanceof Element)) continue;
                Element e = (Element) entries.item(i);
                if (!Arrays.asList("string", "string-array", "plurals").contains(e.getTagName())
                        || "false".equals(e.getAttribute("translatable"))) continue;
                String key = e.getTagName() + "/" + e.getAttribute("name");
                if ("string".equals(e.getTagName())) {
                    result.put(key, args(e));
                } else {
                    NodeList items = e.getElementsByTagName("item");
                    for (int j = 0; j < items.getLength(); j++) {
                        Element item = (Element) items.item(j);
                        String q = item.getAttribute("quantity");
                        if (q.isEmpty() || q.equals("one") || q.equals("other")) {
                            result.put(key + "/" + (q.isEmpty() ? j : q), args(item));
                        }
                    }
                }
            }
        }
        return result;
    }

    private List<String> args(Element e) {
        String value = e.getTextContent();
        List<String> args = new ArrayList<>();
        Matcher matcher = ARG.matcher(value);
        while (matcher.find()) args.add(matcher.group());
        java.util.Collections.sort(args);
        return args;
    }
}
