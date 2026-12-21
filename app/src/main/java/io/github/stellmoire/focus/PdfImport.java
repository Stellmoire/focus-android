package io.github.stellmoire.focus;
import android.content.Context;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.IOException;

final class PdfImport {
    static BookImport.Book read(Context context,byte[] bytes,String fallback)throws IOException{
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try(PDDocument doc=PDDocument.load(bytes)){
            if(doc.isEncrypted()||!doc.getCurrentAccessPermission().canExtractContent())throw new IOException("Защищённый PDF");
            if(doc.getNumberOfPages()>2000)throw new IOException("PDF длиннее 2000 страниц");
            String title=doc.getDocumentInformation().getTitle();
            BookImport.Book b=new BookImport.Book(title==null||title.trim().isEmpty()?fallback:title,"PDF");
            String author=doc.getDocumentInformation().getAuthor();b.author=author==null?"":author;
            PDFTextStripper strip=new PDFTextStripper();strip.setSortByPosition(true);
            for(int i=1;i<=doc.getNumberOfPages();i++){
                strip.setStartPage(i);strip.setEndPage(i);String text=strip.getText(doc);
                if(!text.trim().isEmpty()){b.chapter("Страница "+i);b.paragraph(text);}
            }
            if(b.content.length()==0)throw new IOException("В PDF нет текстового слоя. OCR пока не поддерживается.");
            return b;
        }
    }
}
