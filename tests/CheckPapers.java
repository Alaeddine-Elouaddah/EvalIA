import java.io.File;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

public class CheckPapers {
    public static void main(String[] args) throws Exception {
        try (var pdf = Loader.loadPDF(new File("long.pdf"))) {
            String text = new PDFTextStripper().getText(pdf);
            if (pdf.getNumberOfPages() < 2 || !text.contains("Item 36") || text.contains("[X]"))
                throw new AssertionError("Pagination incorrecte");
            for (int i = 1; i <= pdf.getNumberOfPages(); i++)
                if (!text.contains(i + " / " + pdf.getNumberOfPages())) throw new AssertionError("Pied de page");
            System.out.println("Pagination PASS " + pdf.getNumberOfPages());
        }
        for (String name : new String[]{"sujet", "corrige"}) {
            try (var pdf = Loader.loadPDF(new File(name + ".pdf"))) {
                String text = new PDFTextStripper().getText(pdf);
                boolean key = name.equals("corrige");
                if (!text.contains("tri fusion") || !text.contains("algorithmes")
                        || text.contains("Explication") != key || text.contains("[X]") != key
                        || text.contains("N° étudiant") == key || text.contains("dans tous les cas") != key)
                    throw new AssertionError(text);
                System.out.println(name + " PASS " + pdf.getNumberOfPages());
            }
        }
    }
}
