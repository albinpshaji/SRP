package com.project.Sevana.config.controller.ai;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.project.Sevana.DTO.chat.WebsiteChatRequestDTO;
import com.project.Sevana.DTO.chat.WebsiteChatResponseDTO;
import com.project.Sevana.service.chat.WebsiteChatService;

@RestController
public class WebsiteChatController {

    private final WebsiteChatService websiteChatService;

    public WebsiteChatController(WebsiteChatService websiteChatService) {
        this.websiteChatService = websiteChatService;
    }

    @PostMapping("/ai/website-chat")
    public ResponseEntity<WebsiteChatResponseDTO> chat(@RequestBody WebsiteChatRequestDTO request) {
        return ResponseEntity.ok(websiteChatService.chat(request));
    }
}
