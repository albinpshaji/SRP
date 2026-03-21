package com.project.Sevana.DTO.chat;

import java.util.ArrayList;
import java.util.List;

import lombok.Data;

@Data
public class WebsiteChatRequestDTO {
    private String message;
    private String role;
    private String currentPath;
    private List<WebsiteChatMessageDTO> history = new ArrayList<>();
}
