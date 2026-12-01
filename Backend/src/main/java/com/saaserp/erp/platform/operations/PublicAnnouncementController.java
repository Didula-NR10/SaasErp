package com.saaserp.erp.platform.operations;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicAnnouncementController {
    private final OperationalManagementService operations;
    public PublicAnnouncementController(OperationalManagementService operations){this.operations=operations;}

    @GetMapping("/api/v1/announcements")
    public List<OperationalManagementService.PublicAnnouncement> announcements() {
        return operations.publicAnnouncements();
    }
}
