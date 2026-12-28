// Written by scripts/sync-strings from the Fellix widget's copy. Do not edit.

struct ChatStrings: Equatable {
    let close: String
    let loadFailed: String
    let retry: String
    let launcher: String

    /// The language's words by its first part ("pt-BR" reads "pt"), or English.
    static func speaking(_ tag: String) -> ChatStrings {
        let base = tag.split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map { $0.lowercased() } ?? "en"
        return table[base] ?? table["en"]!
    }

    static let table: [String: ChatStrings] = [
        "ar": ChatStrings(close: "إغلاق المحادثة", loadFailed: "تعذّر فتح المحادثة الآن. تحقّق من اتصالك وحاول مرة أخرى.",
                          retry: "حاول مرة أخرى", launcher: "تحدث معنا"),
        "az": ChatStrings(close: "Çatı bağla", loadFailed: "Çatı aça bilmədik. Bağlantınızı yoxlayıb yenidən cəhd edin.",
                          retry: "Yenidən cəhd et", launcher: "Bizə yazın"),
        "de": ChatStrings(close: "Chat schließen", loadFailed: "Der Chat konnte gerade nicht geöffnet werden. Prüfen Sie Ihre Verbindung und versuchen Sie es erneut.",
                          retry: "Erneut versuchen", launcher: "Schreiben Sie uns"),
        "el": ChatStrings(close: "Κλείσιμο συνομιλίας", loadFailed: "Δεν μπορέσαμε να ανοίξουμε τη συνομιλία αυτή τη στιγμή. Ελέγξτε τη σύνδεσή σας και δοκιμάστε ξανά.",
                          retry: "Δοκιμάστε ξανά", launcher: "Γράψτε μας"),
        "en": ChatStrings(close: "Close chat", loadFailed: "We couldn't open the chat just now. Check your connection and try again.",
                          retry: "Try again", launcher: "Chat with us"),
        "es": ChatStrings(close: "Cerrar el chat", loadFailed: "No hemos podido abrir el chat ahora mismo. Compruebe su conexión e inténtelo de nuevo.",
                          retry: "Reintentar", launcher: "Escríbanos"),
        "fa": ChatStrings(close: "بستن چت", loadFailed: "چت باز نشد. اتصال اینترنت را بررسی کنید و دوباره امتحان کنید.",
                          retry: "تلاش دوباره", launcher: "با ما گفتگو کنید"),
        "fr": ChatStrings(close: "Fermer le chat", loadFailed: "Nous n'avons pas pu ouvrir le chat pour le moment. Vérifiez votre connexion et réessayez.",
                          retry: "Réessayer", launcher: "Écrivez-nous"),
        "it": ChatStrings(close: "Chiudi la chat", loadFailed: "Al momento non riusciamo ad aprire la chat. Controlli la connessione e riprovi.",
                          retry: "Riprova", launcher: "Ci scriva"),
        "kk": ChatStrings(close: "Чатты жабу", loadFailed: "Чатты аша алмадық. Байланысыңызды тексеріп, қайталап көріңіз.",
                          retry: "Қайталау", launcher: "Бізге жазыңыз"),
        "ky": ChatStrings(close: "Чатты жабуу", loadFailed: "Чатты ача алган жокпуз. Байланышыңызды текшерип, кайра аракет кылыңыз.",
                          retry: "Кайра аракет кылуу", launcher: "Бизге жазыңыз"),
        "pl": ChatStrings(close: "Zamknij czat", loadFailed: "Nie udało się teraz otworzyć czatu. Prosimy sprawdzić połączenie i spróbować ponownie.",
                          retry: "Spróbuj ponownie", launcher: "Napisz do nas"),
        "pt": ChatStrings(close: "Fechar o chat", loadFailed: "Não foi possível abrir o chat agora. Verifique a ligação e tente novamente.",
                          retry: "Tentar novamente", launcher: "Fale connosco"),
        "ru": ChatStrings(close: "Закрыть чат", loadFailed: "Не удалось открыть чат. Проверьте подключение и попробуйте ещё раз.",
                          retry: "Повторить", launcher: "Напишите нам"),
        "tk": ChatStrings(close: "Çaty ýap", loadFailed: "Çaty häzir açyp bilmedik. Birikmäňizi barlap, gaýtadan synanyşyň.",
                          retry: "Gaýtadan synanyş", launcher: "Bize ýazyň"),
        "tr": ChatStrings(close: "Sohbeti kapat", loadFailed: "Sohbet şu an açılamadı. Bağlantınızı kontrol edip tekrar deneyin.",
                          retry: "Tekrar dene", launcher: "Bize yazın"),
        "uz": ChatStrings(close: "Chatni yopish", loadFailed: "Chatni hozir ocholmadik. Ulanishingizni tekshiring va qayta urinib koʻring.",
                          retry: "Qayta urinish", launcher: "Bizga yozing"),
    ]
}
