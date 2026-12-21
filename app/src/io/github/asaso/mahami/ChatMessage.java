package io.github.asaso.mahami;

/** رسالة محادثة: لمزوّدي API (محلية) أو مساعدي الشخصي (تُزامَن عبر Drive). */
public class ChatMessage {
    public long id;
    public String uuid;
    public String provider; // assistantSync/meta/gemini/openai
    public String role; // user/assistant (في ملف المزامنة: user/muse)
    public String text;
    public long createdAt;
    public boolean read = true;

    /** 6.3: طلب رد هذه الرسالة أُلغي بزر «إيقاف» (محلي + chat_cancelled). */
    public boolean cancelled = false;

    /** 6.3: رد أخفاه المستخدم محلياً بعد وصوله رغم الإيقاف. */
    public boolean hidden = false;

    /** صور مرفقة base64 لهذا الطلب فقط (0.6.38)؛ لا تُحفظ ولا تُزامَن. */
    public transient java.util.List<String> aiImages;

    public ChatMessage() {}

    public ChatMessage(String uuid, String provider, String role, String text, long createdAt) {
        this.uuid = uuid;
        this.provider = provider;
        this.role = role;
        this.text = text;
        this.createdAt = createdAt;
    }
}
