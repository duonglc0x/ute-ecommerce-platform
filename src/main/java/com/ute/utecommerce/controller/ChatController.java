package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Chat.*;
import com.ute.utecommerce.service.ChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chat;

    @PostMapping("/customer/conversations")
    Room start(@AuthenticationPrincipal Long actor, @Valid @RequestBody Start input) {
        return chat.start(actor, input.shopId());
    }

    @GetMapping("/chat/conversations")
    List<Room> conversations(@AuthenticationPrincipal Long actor, @RequestParam(required=false) Side side) {
        return chat.inbox(actor, side, null);
    }

    @GetMapping("/chat/conversations/{id}")
    Room room(@AuthenticationPrincipal Long actor, @PathVariable Long id) {
        return chat.room(actor, id);
    }

    @GetMapping("/chat/unread-count")
    Unread unread(@AuthenticationPrincipal Long actor, @RequestParam(required=false) Side side) {
        return chat.unread(actor, side);
    }

    @GetMapping("/chat/conversations/{id}/messages")
    History history(@AuthenticationPrincipal Long actor, @PathVariable Long id,
                    @RequestParam(required=false) @Positive Long beforeId,
                    @RequestParam(required=false) @Positive Long afterId) {
        return chat.history(actor, id, beforeId, afterId);
    }

    @PutMapping("/chat/conversations/{id}/read")
    void read(@AuthenticationPrincipal Long actor, @PathVariable Long id, @Valid @RequestBody Read input) {
        if (!id.equals(input.conversationId())) throw new ResponseStatusException(BAD_REQUEST);
        chat.read(actor, input);
    }

    @PostMapping(value="/chat/conversations/{id}/images", consumes="multipart/form-data")
    Entry upload(@AuthenticationPrincipal Long actor, @PathVariable Long id,
                 @RequestPart("image") MultipartFile image) {
        return chat.image(actor, id, image);
    }
}
