package ru.vlad.valerioncinema;

public final class TrackLabelCheck {
    public static void main(String[] args){
        String dd="Dolby Digital 5.1";
        for(String raw:new String[]{"Dub, iTunes 5.1 ch","Dub, iTunes (5.1)","Dub, iTunes [5.1ch]",
                "Dub, iTunes · Dolby Digital 5.1","Dub, iTunes • 5.1 ch",
                "Dub, iTunes Dolby Digital 5.1 (Dolby Digital 5.1)","Dub, iTunes 5.1 кан."}){
            String label=TrackLabel.clean(raw,dd,dd,"5.1");
            assert label.equals("Dub, iTunes"):raw+" -> "+label;
        }
        assert TrackLabel.clean("5.1 ch",dd,dd,"5.1").isEmpty();
        assert TrackLabel.clean("iTunes · Dolby Digital 5.1 ch",dd,dd,"5.1").equals("iTunes");
        assert TrackLabel.clean("Дубляж · 2x2",dd,dd,"5.1").equals("Дубляж · 2x2");
        assert TrackLabel.clean("Studio (7.1)",dd,dd,"5.1").equals("Studio (7.1)");
        assert TrackLabel.clean("Studio (Dolby Atmos)","Dolby Digital Plus 5.1","Dolby Atmos","5.1").equals("Studio");
        System.out.println("Track labels preserve names and avoid duplicate channel counts");
    }
}
