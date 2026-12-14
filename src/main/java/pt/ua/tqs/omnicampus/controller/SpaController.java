package pt.ua.tqs.omnicampus.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** React Router owns these paths; a refresh or a deep link must still load the SPA (frontend/src/main.tsx). */
@Controller
public class SpaController {

    @GetMapping({"/login", "/register", "/map", "/activity", "/plans", "/problems", "/profile", "/terminals/*",
        "/home/*", "/operator/*", "/technician/*", "/client/*"})
    public String spa() {
        return "forward:/index.html";
    }
}
