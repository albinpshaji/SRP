package com.project.Sevana.service.chat;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.project.Sevana.DTO.chat.WebsiteChatRequestDTO;
import com.project.Sevana.DTO.chat.WebsiteChatResponseDTO;

class WebsiteChatServiceTest {

    @Test
    void returnsFallbackDonationHelp() {
        WebsiteChatService service = new WebsiteChatService(false, "gemini", "", "", "gemini-2.5-flash", 20000, "https://generativelanguage.googleapis.com");

        WebsiteChatRequestDTO request = new WebsiteChatRequestDTO();
        request.setMessage("How do I donate an item?");
        request.setRole("DONOR");

        WebsiteChatResponseDTO response = service.chat(request);

        assertTrue(response.isFallbackUsed());
        assertTrue(response.getAnswer().toLowerCase().contains("donate"));
        assertTrue(response.getSuggestions().size() > 0);
    }

    @Test
    void returnsFallbackLogisticsHelp() {
        WebsiteChatService service = new WebsiteChatService(false, "gemini", "", "", "gemini-2.5-flash", 20000, "https://generativelanguage.googleapis.com");

        WebsiteChatRequestDTO request = new WebsiteChatRequestDTO();
        request.setMessage("What does the logistics page do?");
        request.setRole("NGO");

        WebsiteChatResponseDTO response = service.chat(request);

        assertTrue(response.getAnswer().toLowerCase().contains("logistics"));
        assertTrue(response.getAnswer().toLowerCase().contains("route"));
    }

    @Test
    void usesKnownFallbackBeforeTryingGemini() {
        WebsiteChatService service = new WebsiteChatService(true, "gemini", "dummy-key", "", "gemini-2.5-flash", 20000, "https://generativelanguage.googleapis.com");

        WebsiteChatRequestDTO request = new WebsiteChatRequestDTO();
        request.setMessage("How do I donate an item?");
        request.setRole("DONOR");

        WebsiteChatResponseDTO response = service.chat(request);

        assertTrue(response.isFallbackUsed());
        assertTrue(response.getAnswer().toLowerCase().contains("donate"));
    }
}
