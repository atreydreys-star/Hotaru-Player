package ru.vlad.valerioncinema;

import java.util.regex.Pattern;

/** Retain studio/translation names and remove redundant technical suffixes from track tags. */
final class TrackLabel {
    private TrackLabel(){}
    static String clean(String raw,String source,String output,String layout){
        String text=raw.trim();
        String previous;
        do{
            previous=text;
            text=strip(text,source);
            if(!output.equalsIgnoreCase(source))text=strip(text,output);
            if(!text.equals(previous))continue;
            if(!layout.isEmpty() && source.endsWith(layout)){
                String count=Pattern.quote(layout);
                String suffix=count+"(?:\\s*(?:ch(?:annels?)?\\.?|кан(?:ала|алов)?\\.?))?";
                text=text.replaceFirst("(?iu)(?:^|\\s+|\\s*[·•|,–—-]\\s*)(?:"+suffix+"|\\(\\s*"+suffix+
                        "\\s*\\)|\\[\\s*"+suffix+"\\s*\\])$","").trim();
                if(!text.equals(previous))text=strip(text,source.substring(0,source.length()-layout.length()).trim());
            }
        }while(!text.equals(previous));
        return text;
    }
    private static String strip(String label,String format){
        if(format.isEmpty())return label;
        if(label.equalsIgnoreCase(format))return "";
        for(String suffix:new String[]{"("+format+")","["+format+"]"," · "+format," | "+format," - "+format,", "+format," "+format}){
            int offset=label.length()-suffix.length();
            if(offset>=0 && label.regionMatches(true,offset,suffix,0,suffix.length()))return label.substring(0,offset).trim();
        }
        return label;
    }
}
