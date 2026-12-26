package demo.migration;

/** 一行数据。key 用来排序和配对，values 是要比的各列，已经换成统一写法，null 就是数据库里的 NULL。 */
record Row(Comparable<?>[] key, String[] values) {

    @SuppressWarnings({"unchecked", "rawtypes"})
    int compareKey(Row other) {
        for (int i = 0; i < key.length; i++) {
            int c = ((Comparable) key[i]).compareTo(other.key[i]);
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    interface Source {
        /** 按 key 从小到大一行一行给，没有了返回 null。 */
        Row next() throws Exception;
    }
}
