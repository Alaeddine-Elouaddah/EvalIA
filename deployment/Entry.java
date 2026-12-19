package ma.ensiasd.web;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;

public class Entry extends HttpServlet {
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        response.setHeader("Cache-Control","no-cache");
        request.getRequestDispatcher("/index.html").forward(request,response);
    }
}
