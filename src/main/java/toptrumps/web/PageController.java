package toptrumps.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Invite links are handled by the front end, so they open the same page as "/". */
@Controller
class PageController {

    @GetMapping("/join/{code}")
    String invite() {
        return "forward:/index.html";
    }
}
