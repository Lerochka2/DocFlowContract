import csv
import random
from pathlib import Path


RANDOM_SEED = 42
SAMPLES_PER_CLASS = 120
EXTRA_CHANGE_SAMPLES = 40

OUTPUT_PATH = Path("data") / "documents_dataset.csv"

random.seed(RANDOM_SEED)


ORGANIZATIONS = [
    'ООО "Альфа"',
    'ООО "БелТех"',
    'ЗАО "Вектор"',
    'ОАО "СтройИнвест"',
    'ООО "ИнфоСистемы"',
    'УП "БелСервис"',
    'ООО "ПромЛогистика"',
    'ЗАО "ТехноПлюс"',
]

SUBJECTS = [
    "поставка компьютерного оборудования",
    "оказание консультационных услуг",
    "разработка программного обеспечения",
    "техническое обслуживание оборудования",
    "поставка офисной мебели",
    "оказание транспортных услуг",
    "выполнение проектных работ",
    "информационное сопровождение",
]

CURRENCIES = [
    "белорусских рублей",
    "долларов США",
    "евро",
]

APPENDIX_TYPES = [
    "спецификация",
    "график поставки",
    "перечень оборудования",
    "техническое задание",
    "калькуляция стоимости",
    "перечень оказываемых услуг",
]


def random_number() -> str:
    return f"{random.randint(1, 999)}/{random.randint(1, 99)}"


def random_date() -> str:
    day = random.randint(1, 28)
    month = random.randint(1, 12)
    year = random.choice([2024, 2025, 2026])

    return f"{day:02d}.{month:02d}.{year}"


def future_date() -> str:
    """создаёт дату позже годов исходных учебных договоров."""
    day = random.randint(1, 28)
    month = random.randint(1, 12)
    year = random.choice([2027, 2028, 2029])
    return f"{day:02d}.{month:02d}.{year}"


def random_amount() -> str:
    return f"{random.randint(500, 150000):,}".replace(",", " ")


def contract_sample() -> tuple[str, str]:
    """создаёт вымышленный текст основного договора."""
    seller = random.choice(ORGANIZATIONS)
    buyer = random.choice([item for item in ORGANIZATIONS if item != seller])
    subject = random.choice(SUBJECTS)
    # сохраняем последовательность генерации и исправляем несовместимые предметы.
    supply_subject = (
        subject if subject.startswith("поставка") else "поставка офисной мебели"
    )
    service_subject = (
        subject if not subject.startswith("поставка") else "выполнение проектных работ"
    )

    variants = [
        (
            f"ДОГОВОР № {random_number()} от {random_date()}. "
            f"{seller}, именуемое в дальнейшем Исполнитель, и {buyer}, "
            f"именуемое Заказчик, заключили настоящий договор. "
            f"Предметом договора является {subject}. "
            f"Стоимость договора составляет {random_amount()} "
            f"{random.choice(CURRENCIES)}. "
            f"Стороны определили порядок расчетов, права и обязанности, "
            f"ответственность и срок действия договора."
        ),
        (
            f"Договор поставки № {random_number()}. "
            f"Поставщик {seller} обязуется передать товар, а покупатель "
            f"{buyer} принять и оплатить его. "
            f"Предмет договора: {supply_subject}. "
            f"Цена договора составляет {random_amount()} "
            f"{random.choice(CURRENCIES)}. "
            f"Настоящий договор вступает в силу с момента подписания сторонами."
        ),
        (
            f"ДОГОВОР оказания услуг № {random_number()} от {random_date()}. "
            f"Заказчик {buyer} поручает, а Исполнитель {seller} принимает "
            f"на себя обязательства по выполнению работ: {service_subject}. "
            f"Сроки выполнения работ, стоимость, порядок приемки и "
            f"ответственность сторон определяются настоящим договором."
        ),
    ]

    index = random.randrange(len(variants))
    return variants[index], f"CONTRACT:template_{index}"


def amendment_change_sample() -> tuple[str, str]:
    """создаёт короткий пример соглашения об изменении договора."""
    organization = random.choice(ORGANIZATIONS)
    point = random.randint(1, 9)
    change_clause = random.choice(
        [
            f"Стоимость договора изменить и установить в размере {random_amount()} "
            f"{random.choice(CURRENCIES)}.",
            f"Пункт о цене изложить в новой редакции: цена составляет "
            f"{random_amount()} {random.choice(CURRENCIES)}.",
            "Предмет договора дополнить услугами по настройке оборудования; "
            "объём работ увеличить.",
            f"Срок поставки товара перенести на {future_date()}; срок действия "
            "самого договора сохраняется без изменений.",
            f"Срок действия договора продлить до {future_date()}, а стоимость "
            f"услуг изменить до {random_amount()} белорусских рублей.",
            "Приложение со спецификацией заменить новой редакцией: изменить "
            "ассортимент и количество товаров.",
            "Порядок оплаты изменить: вместо оплаты после приёмки установить "
            "предварительную оплату части стоимости.",
            "Стороны согласовали изменение порядка расчётов; договор в "
            "остальной части действует на прежних условиях.",
            "Стороны согласовали изменение объёма услуг; договор в остальной "
            "части действует без изменений.",
        ]
    )

    variants = [
        (
            f"ДОПОЛНИТЕЛЬНОЕ СОГЛАШЕНИЕ № {random_number()} "
            f"к договору № {random_number()} от {random_date()}. "
            f"Стороны договорились внести изменения в условия договора. "
            f"Пункт {point}.1 договора изложить в новой редакции. "
            f"{change_clause} "
            f"Остальные условия договора остаются без изменений."
        ),
        (
            f"Дополнительное соглашение к договору № {random_number()}. "
            f"{organization} и вторая сторона пришли к соглашению изменить "
            f"отдельные положения ранее заключенного договора. "
            f"Пункт {point}.2 считать утратившим силу и изложить "
            f"соответствующий раздел в новой редакции. "
            f"{change_clause} "
            f"Настоящее дополнительное соглашение является неотъемлемой "
            f"частью договора."
        ),
        (
            f"ДОПОЛНИТЕЛЬНОЕ СОГЛАШЕНИЕ от {random_date()}. "
            f"В связи с изменением условий сотрудничества стороны решили "
            f"внести изменения в договор № {random_number()}. "
            f"{change_clause} "
            f"Все остальные положения договора сохраняют свою силу."
        ),
    ]

    index = random.randrange(len(variants))
    return variants[index], f"AMENDMENT_CHANGE:template_{index}"


def amendment_change_full_document_sample() -> str:
    """создаёт длинный пример соглашения с лексикой реальных PDF-форм."""
    base = random.choice(
        [
            "договору поставки",
            "договору оказания услуг",
            "договору подряда",
            "основному договору",
        ]
    )
    change = random.choice(
        [
            "изменить цену",
            "уточнить предмет договора",
            "изменить объем работ",
            "скорректировать порядок оплаты",
            "изменить условия поставки",
            "дополнить перечень услуг",
            "заменить реквизиты стороны",
        ]
    )
    return (
        f"ДОПОЛНИТЕЛЬНОЕ СОГЛАШЕНИЕ № {random.randint(1, 99)}\n"
        f"к {base} № DF-{random.randint(1, 999)}/25\n"
        "г. Минск\n"
        "Стороны заключили настоящее дополнительное соглашение "
        f"к ранее заключенному {base}.\n"
        "1. Изменения в условиях договора. "
        f"Стороны согласовали {change}. "
        f"Пункт {random.randint(1, 12)}.{random.randint(1, 9)} "
        "договора изложить в новой редакции. "
        f"Новая стоимость составляет {random.randint(1000, 99000)} "
        "белорусских рублей. "
        "2. Права и обязанности сторон, порядок расчетов, срок "
        "действия договора и остальные условия, не затронутые настоящим "
        "соглашением, сохраняют силу. Настоящее дополнительное "
        "соглашение является неотъемлемой частью договора. "
        "Реквизиты и подписи сторон."
    )


def amendment_prolongation_sample() -> tuple[str, str]:
    """создаёт пример соглашения о продлении срока договора."""
    new_date = future_date()
    term_clause = random.choice(
        [
            f"Стороны договорились продлить срок действия договора до {new_date}.",
            f"Дату окончания действия договора перенести на {new_date}.",
            f"Срок действия договора пролонгировать до {new_date}.",
            f"Пункт о сроке действия изложить в новой редакции: договор "
            f"действует до {new_date}.",
            f"Стороны согласовали продолжение действия договора до {new_date}.",
            f"Договор сохраняет силу до {new_date} вместо прежней даты "
            "прекращения его действия.",
        ]
    )
    variants = [
        (
            f"ДОПОЛНИТЕЛЬНОЕ СОГЛАШЕНИЕ № {random_number()} "
            f"к договору № {random_number()}. "
            f"{term_clause} "
            f"В части, не затронутой настоящим соглашением, "
            f"условия договора остаются без изменений."
        ),
        (
            f"Дополнительное соглашение о пролонгации договора "
            f"№ {random_number()} от {random_date()}. "
            f"{term_clause} "
            f"Остальные условия договора сохраняют юридическую силу."
        ),
        (
            f"ДОПОЛНИТЕЛЬНОЕ СОГЛАШЕНИЕ. "
            f"Стороны согласовали изменение срока действия договора "
            f"№ {random_number()}. {term_clause} "
            f"Цена и предмет заключенного договора остаются прежними."
        ),
    ]

    index = random.randrange(len(variants))
    return variants[index], f"AMENDMENT_PROLONGATION:template_{index}"


def appendix_sample() -> tuple[str, str]:
    """создаёт пример приложения к договору."""
    appendix_type = random.choice(APPENDIX_TYPES)

    variants = [
        (
            f"ПРИЛОЖЕНИЕ № {random.randint(1, 10)} "
            f"к договору № {random_number()} от {random_date()}. "
            f"{appendix_type.capitalize()}. "
            f"Настоящее приложение является неотъемлемой частью договора. "
            f"В приложении определяется перечень позиций, количество, "
            f"стоимость и иные характеристики."
        ),
        (
            f"Приложение к договору № {random_number()}. "
            f"{appendix_type.capitalize()} по предмету договора: "
            f"{random.choice(SUBJECTS)}. "
            f"Стороны согласовали настоящий документ как составную "
            f"и неотъемлемую часть основного договора."
        ),
        (
            f"ПРИЛОЖЕНИЕ № {random.randint(1, 8)}. "
            f"К договору от {random_date()} № {random_number()}. "
            f"Документ содержит {appendix_type}, сроки выполнения, "
            f"объем и стоимость работ. "
            f"Условия настоящего приложения применяются совместно "
            f"с условиями основного договора."
        ),
    ]

    index = random.randrange(len(variants))
    return variants[index], f"APPENDIX:template_{index}"


GENERATORS = {
    "CONTRACT": contract_sample,
    "AMENDMENT_CHANGE": amendment_change_sample,
    "AMENDMENT_PROLONGATION": amendment_prolongation_sample,
    "APPENDIX": appendix_sample,
}

# короткие вымышленные документы закрывают конкретные структурные пробелы.
TARGETED_SAMPLES = [
    (
        "Договор технического обслуживания № 11. Исполнитель обслуживает оборудование, "
        "заказчик оплачивает услуги. Цена и порядок приемки согласованы. "
        "Если стороны не заявят возражений, договор автоматически продлевается на год.",
        "CONTRACT",
        "CONTRACT:target_auto_renewal",
    ),
    (
        "Договор поставки № 12. Поставщик передает офисные столы, покупатель "
        "принимает и оплачивает товар. Ассортимент и количество указаны в "
        "спецификации, являющейся приложением к настоящему договору.",
        "CONTRACT",
        "CONTRACT:target_reference_to_appendix",
    ),
    (
        "Соглашение сторон к договору № 21. Пункт о сроке действия изложить "
        "в новой редакции: договор действует до 31 декабря 2028 года. "
        "Другие условия остаются прежними.",
        "AMENDMENT_PROLONGATION",
        "AMENDMENT_PROLONGATION:target_term_only",
    ),
    (
        "Соглашение к договору № 22. Стороны установили новую дату окончания "
        "действия договора — 30 июня 2029 года. Предмет, цена и порядок оплаты "
        "не изменяются.",
        "AMENDMENT_PROLONGATION",
        "AMENDMENT_PROLONGATION:target_term_only",
    ),
    (
        "Соглашение сторон к договору № 31. Пункт о цене изложить в новой "
        "редакции: стоимость услуг составляет 25000 рублей. Срок действия "
        "договора остаётся прежним.",
        "AMENDMENT_CHANGE",
        "AMENDMENT_CHANGE:target_price",
    ),
    (
        "Протокол согласования новых условий к договору № 32. Предмет договора "
        "дополнить услугой настройки оборудования. Пункт 1.1 изложить в "
        "новой редакции. Остальные условия сохраняются.",
        "AMENDMENT_CHANGE",
        "AMENDMENT_CHANGE:target_subject",
    ),
    (
        "Соглашение к договору № 33. Срок действия установить до 31 декабря "
        "2028 года. Стоимость работ изменить до 43000 рублей. Прочие условия "
        "договора не затронуты.",
        "AMENDMENT_CHANGE",
        "AMENDMENT_CHANGE:target_mixed",
    ),
    (
        "Соглашение к договору поставки № 34. Приложение 1 заменить новой "
        "спецификацией: изменены ассортимент и количество товара. Прежняя "
        "редакция приложения утрачивает силу.",
        "AMENDMENT_CHANGE",
        "AMENDMENT_CHANGE:target_appendix_replacement",
    ),
    (
        "Спецификация к договору поставки № 41. Таблица: наименование товара, "
        "единица измерения, количество, цена за единицу, стоимость, срок поставки. "
        "Позиция 1: принтер, 3 штуки, 900 рублей.",
        "APPENDIX",
        "APPENDIX:target_table",
    ),
    (
        "График оказания услуг к договору № 42. Таблица этапов: этап, дата, "
        "объём и ответственный. Первый этап — настройка, второй — обучение. "
        "График применяется при исполнении основного договора.",
        "APPENDIX",
        "APPENDIX:target_schedule",
    ),
]


def main() -> None:
    """собирает размеченные примеры и записывает обучающий набор в CSV."""
    OUTPUT_PATH.parent.mkdir(
        parents=True,
        exist_ok=True,
    )

    rows: list[dict[str, str]] = []

    for label, generator in GENERATORS.items():
        for _ in range(SAMPLES_PER_CLASS):
            text, family = generator()
            rows.append(
                {
                    "text": text,
                    "label": label,
                    "family": family,
                }
            )

    # перемешиваем прежние примеры и добавляем длинные соглашения после них.
    random.shuffle(rows)

    for _ in range(EXTRA_CHANGE_SAMPLES):
        rows.append(
            {
                "text": amendment_change_full_document_sample(),
                "label": "AMENDMENT_CHANGE",
                "family": "AMENDMENT_CHANGE:full_document",
            }
        )

    rows.extend(
        {"text": text, "label": label, "family": family}
        for text, label, family in TARGETED_SAMPLES
    )

    with OUTPUT_PATH.open(
        "w",
        encoding="utf-8",
        newline="",
    ) as csv_file:
        writer = csv.DictWriter(
            csv_file,
            fieldnames=["text", "label", "family"],
            lineterminator="\n",
        )

        writer.writeheader()
        writer.writerows(rows)

    print(f"Dataset created: {OUTPUT_PATH}")
    print(f"Total samples: {len(rows)}")

    for label in GENERATORS:
        count = sum(1 for row in rows if row["label"] == label)

        print(f"{label}: {count}")


if __name__ == "__main__":
    main()
