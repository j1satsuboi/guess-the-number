package ru.guessnumber.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class Protocol {
    public static final ObjectMapper JSON = new ObjectMapper();
    public static ObjectNode message(String type) { return JSON.createObjectNode().put("type", type); }
    private Protocol() {}
}
