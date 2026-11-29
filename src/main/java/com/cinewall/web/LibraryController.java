package com.cinewall.web;

import com.cinewall.config.AppProperties;
import com.cinewall.library.LibraryService;
import com.cinewall.library.MediaCard;
import com.cinewall.library.MediaDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class LibraryController {

    private final LibraryService library;
    private final AppProperties props;

    public LibraryController(LibraryService library, AppProperties props) {
        this.library = library;
        this.props = props;
    }

    @GetMapping("/library")
    public List<MediaCard> library() {
        return library.cards();
    }

    @GetMapping("/media/{id}")
    public MediaDetail detail(@PathVariable Long id) {
        return library.detail(id);
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of(
                "libraryRoot", Path.of(props.libraryRoot()).toAbsolutePath().normalize().toString(),
                "tmdbEnabled", props.tmdb().enabled(),
                "version", "0.1.0");
    }
}