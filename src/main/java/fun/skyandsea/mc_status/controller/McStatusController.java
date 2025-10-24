package fun.skyandsea.mc_status.controller;

import fun.skyandsea.mc_status.model.ServerStatus;
import fun.skyandsea.mc_status.service.McStatusService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/mc")
public class McStatusController {

    private final McStatusService service;

    public McStatusController(McStatusService service) {
        this.service = service;
    }

    @GetMapping("/status")
    public ResponseEntity<ServerStatus> status(
            @RequestParam String host,
            @RequestParam(required = false, defaultValue = "25565") int port,
            @RequestParam(required = false, defaultValue = "754") int protocolVersion,
            @RequestParam(required = false) Long clientTimestamp
    ) {
        ServerStatus status = service.queryStatus(host, port, protocolVersion, 5000);
        if (clientTimestamp != null) {
            status.setClientTimestamp(clientTimestamp);
        }
        return ResponseEntity.ok(status);
    }
}