package com.krikbuzz.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Forwards client-side React Router paths to index.html in single-origin deployment.
 */
@Controller
public class SpaForwardController {

    @GetMapping({"/match/{matchId}", "/match/{matchId}/{tab}", "/login", "/signup", "/admin", "/profile", "/profile/edit", "/profile/settings", "/u/{username}"})
    public String forward() {
        return "forward:/index.html";
    }
}
