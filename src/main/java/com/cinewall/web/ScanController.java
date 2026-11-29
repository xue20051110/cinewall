package com.cinewall.web;

import com.cinewall.library.LibraryService;
import com.cinewall.library.ScanResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ScanController {

    private final LibraryService library;

    public ScanController(LibraryService library) {
        this.library = library;
    }

    @PostMapping("/scan")
    public ScanResult scan(@RequestParam(defaultValue = "false") boolean reset) {
        return library.scan(reset);
    }
}