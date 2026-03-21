package com.project.Sevana.DTO.chat;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class WebsiteChatResponseDTO {
    private String answer;
    private boolean fallbackUsed;
    private List<String> suggestions = new ArrayList<>();
}
