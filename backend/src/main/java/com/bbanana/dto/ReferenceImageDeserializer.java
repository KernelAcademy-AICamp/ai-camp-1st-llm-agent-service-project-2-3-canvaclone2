package com.bbanana.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * referenceImage 필드를 String 또는 List<String>로 역직렬화하는 커스텀 역직렬화기
 * 
 * JSON에서 배열이 오면 List<String>로, 문자열이 오면 String으로 변환
 */
public class ReferenceImageDeserializer extends JsonDeserializer<Object> {
    
    @Override
    public Object deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        JsonToken token = p.getCurrentToken();
        
        if (token == JsonToken.VALUE_NULL) {
            return null;
        }
        
        if (token == JsonToken.VALUE_STRING) {
            // 문자열인 경우 그대로 반환
            return p.getText();
        }
        
        if (token == JsonToken.START_ARRAY) {
            // 배열인 경우 List<String>로 변환
            List<String> list = new ArrayList<>();
            while (p.nextToken() != JsonToken.END_ARRAY) {
                if (p.getCurrentToken() == JsonToken.VALUE_STRING) {
                    list.add(p.getText());
                } else if (p.getCurrentToken() == JsonToken.VALUE_NULL) {
                    // null 값은 건너뜀
                    continue;
                } else {
                    // 다른 타입은 문자열로 변환
                    list.add(p.getValueAsString());
                }
            }
            return list;
        }
        
        // 다른 타입은 문자열로 변환
        return p.getValueAsString();
    }
}

