# =============================================================================
# Imagem Docker do gateway (serviço base).
# Usa dois estágios, igual ao serviço product:
#   1) "build": imagem com JDK completo e Maven, que compila e gera o .jar;
#   2) "runtime": imagem menor só com o JRE, que apenas executa o .jar.
# Assim a imagem final não carrega o código-fonte nem as ferramentas de build.
# =============================================================================

# ---- Estágio 1: build ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
# Copia primeiro só o wrapper e o pom.xml para o Docker reaproveitar o cache das
# dependências quando apenas o código-fonte mudar.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# sed remove quebras de linha do Windows (\r) do mvnw, que quebrariam o script no Linux.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -q dependency:go-offline
COPY src/ src/
RUN ./mvnw -q clean package -DskipTests

# ---- Estágio 2: runtime ----
FROM eclipse-temurin:25-jre
WORKDIR /app
# Roda com um usuário sem privilégios em vez do root (boa prática de segurança).
RUN useradd --system --no-create-home appuser
COPY --from=build /app/target/*.jar app.jar
USER appuser
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
