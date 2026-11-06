import psycopg2

class database:
    def __init__(self) -> None:
        self.connection = psycopg2.connect(
            dbname="hamstermind_db",
            user="root",
            password="root",
            host="localhost",
            port="5432"
        )
        self.cursor = self.connection.cursor()

    def exec(self, query):
        self.cursor.execute(query)
        self.connection.commit()

    def __del__(self):
        self.cursor.close()
        self.connection.close()

db = database()
