package juloo.keyboard2.media.network;

import java.util.List;

public class GiphyResponse {
    public List<Data> data;

    public static class Data {
        public String id;
        public String title;
        public Images images;
    }

    public static class Images {
        public Image fixed_width;
        public Image fixed_width_small;
        public Image fixed_height;
    }

    public static class Image {
        public String url;
        public String width;
        public String height;
        public String size;
    }
}
