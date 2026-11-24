package com.smarthire.notification.dto;

import java.io.Serializable;
import java.util.UUID;

public record EmailMessage(
        UUID recipientId,
        String recipientEmail,
        String subject,
        String content,
        String templateName
) implements Serializable {}
